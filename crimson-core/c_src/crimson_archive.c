#include "crimson_archive.h"

#include <archive.h>
#include <archive_entry.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

typedef struct crimson_cancel_state {
    atomic_int cancelled;
} crimson_cancel_state;

typedef struct crimson_progress_state {
    pthread_mutex_t mu;
    char current_path[1024];
    size_t path_len;
    uint64_t entry_bytes;
    uint64_t entry_total;
    uint64_t total_bytes;
    uint64_t chunks_read;
} crimson_progress_state;

typedef struct crimson_la_reader {
    struct archive *a;
    struct archive_entry *entry;
    char last_err[512];
} crimson_la_reader;

typedef struct crimson_la_writer {
    struct archive *a;
    struct archive_entry *entry;
    char last_err[512];
} crimson_la_writer;

static void copy_cstr_slice(
    const char *src,
    uint8_t *dst,
    size_t dst_cap,
    uint64_t *out_len
) {
    if (!src) {
        if (out_len) *out_len = 0;
        return;
    }
    size_t n = strlen(src);
    if (out_len) *out_len = (uint64_t)n;
    if (dst && dst_cap > 0) {
        size_t copy_n = n < dst_cap ? n : dst_cap;
        memcpy(dst, src, copy_n);
    }
}

static char *dup_slice_cstr(const uint8_t *ptr, size_t len) {
    if (!ptr || len == 0) return NULL;
    char *s = (char *)malloc(len + 1);
    if (!s) return NULL;
    memcpy(s, ptr, len);
    s[len] = '\0';
    if (strlen(s) != len) {
        free(s);
        return NULL;
    }
    return s;
}

static void record_err_buf(char out[512], struct archive *a) {
    const char *msg = a ? archive_error_string(a) : "null archive handle";
    if (!msg) msg = "libarchive error";
    size_t n = strlen(msg);
    if (n >= 512) n = 511;
    memcpy(out, msg, n);
    out[n] = '\0';
}

/* ---------------- Cross-thread Cancel Token ---------------- */

uint64_t crimson_cancel_create(void) {
    crimson_cancel_state *s = (crimson_cancel_state *)calloc(1, sizeof(crimson_cancel_state));
    if (!s) return 0;
    atomic_init(&s->cancelled, 0);
    return (uint64_t)(uintptr_t)s;
}

void crimson_cancel_set(uint64_t handle, int32_t cancelled) {
    crimson_cancel_state *s = (crimson_cancel_state *)(uintptr_t)handle;
    if (!s) return;
    atomic_store_explicit(&s->cancelled, cancelled ? 1 : 0, memory_order_release);
}

int32_t crimson_cancel_is_set(uint64_t handle) {
    crimson_cancel_state *s = (crimson_cancel_state *)(uintptr_t)handle;
    if (!s) return 0;
    return atomic_load_explicit(&s->cancelled, memory_order_acquire) ? 1 : 0;
}

void crimson_cancel_destroy(uint64_t handle) {
    crimson_cancel_state *s = (crimson_cancel_state *)(uintptr_t)handle;
    free(s);
}

/* ---------------- Thread-safe Progress Snapshot ---------------- */

uint64_t crimson_progress_create(void) {
    crimson_progress_state *p = (crimson_progress_state *)calloc(1, sizeof(crimson_progress_state));
    if (!p) return 0;
    if (pthread_mutex_init(&p->mu, NULL) != 0) {
        free(p);
        return 0;
    }
    return (uint64_t)(uintptr_t)p;
}

void crimson_progress_update(
    uint64_t handle,
    const uint8_t *path_ptr,
    size_t path_len,
    uint64_t entry_bytes,
    uint64_t entry_total,
    uint64_t total_bytes,
    uint64_t chunks_read
) {
    crimson_progress_state *p = (crimson_progress_state *)(uintptr_t)handle;
    if (!p) return;
    pthread_mutex_lock(&p->mu);
    if (path_ptr && path_len > 0) {
        size_t n = path_len < (sizeof(p->current_path) - 1) ? path_len : (sizeof(p->current_path) - 1);
        memcpy(p->current_path, path_ptr, n);
        p->current_path[n] = '\0';
        p->path_len = n;
    } else {
        p->current_path[0] = '\0';
        p->path_len = 0;
    }
    p->entry_bytes = entry_bytes;
    p->entry_total = entry_total;
    p->total_bytes = total_bytes;
    p->chunks_read = chunks_read;
    pthread_mutex_unlock(&p->mu);
}

int32_t crimson_progress_read(
    uint64_t handle,
    uint8_t *out_path_ptr,
    size_t out_path_cap,
    uint64_t *out_path_len,
    uint64_t *out_entry_bytes,
    uint64_t *out_entry_total,
    uint64_t *out_total_bytes,
    uint64_t *out_chunks_read
) {
    crimson_progress_state *p = (crimson_progress_state *)(uintptr_t)handle;
    if (!p) return CRIMSON_LA_ERROR;
    pthread_mutex_lock(&p->mu);
    if (out_path_len) *out_path_len = (uint64_t)p->path_len;
    if (out_path_ptr && out_path_cap > 0 && p->path_len > 0) {
        size_t copy_n = p->path_len < out_path_cap ? p->path_len : out_path_cap;
        memcpy(out_path_ptr, p->current_path, copy_n);
    }
    if (out_entry_bytes) *out_entry_bytes = p->entry_bytes;
    if (out_entry_total) *out_entry_total = p->entry_total;
    if (out_total_bytes) *out_total_bytes = p->total_bytes;
    if (out_chunks_read) *out_chunks_read = p->chunks_read;
    pthread_mutex_unlock(&p->mu);
    return CRIMSON_LA_OK;
}

void crimson_progress_destroy(uint64_t handle) {
    crimson_progress_state *p = (crimson_progress_state *)(uintptr_t)handle;
    if (!p) return;
    pthread_mutex_destroy(&p->mu);
    free(p);
}

/* ---------------- Streaming Reader ---------------- */

uint64_t crimson_la_open_read(const uint8_t *path_ptr, size_t path_len, uint64_t block_size) {
    char *cpath = dup_slice_cstr(path_ptr, path_len);
    if (!cpath) return 0;

    crimson_la_reader *r = (crimson_la_reader *)calloc(1, sizeof(crimson_la_reader));
    if (!r) {
        free(cpath);
        return 0;
    }

    r->a = archive_read_new();
    if (!r->a) {
        free(r);
        free(cpath);
        return 0;
    }

    archive_read_support_filter_all(r->a);
    archive_read_support_format_all(r->a);
    /* Support raw single-stream files (.gz, .xz, .lz4, .zst) cleanly too. */
    archive_read_support_format_raw(r->a);

    size_t bs = block_size > 0 ? (size_t)block_size : CRIMSON_CHUNK_BYTES;
    int rc = archive_read_open_filename(r->a, cpath, bs);
    free(cpath);

    if (rc != ARCHIVE_OK) {
        archive_read_free(r->a);
        free(r);
        return 0;
    }
    return (uint64_t)(uintptr_t)r;
}

int32_t crimson_la_next_entry(
    uint64_t handle,
    uint8_t *out_path_ptr,
    size_t out_path_cap,
    uint64_t *out_path_len,
    uint64_t *out_size,
    uint8_t *out_is_dir,
    uint8_t *out_is_symlink,
    uint8_t *out_link_ptr,
    size_t out_link_cap,
    uint64_t *out_link_len
) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r || !r->a) return CRIMSON_LA_ERROR;

    struct archive_entry *entry = NULL;
    int rc = archive_read_next_header(r->a, &entry);
    if (rc == ARCHIVE_EOF) {
        r->entry = NULL;
        return CRIMSON_LA_EOF;
    }
    if (rc != ARCHIVE_OK && rc != ARCHIVE_WARN) {
        record_err_buf(r->last_err, r->a);
        return CRIMSON_LA_ERROR;
    }
    r->entry = entry;

    const char *p = archive_entry_pathname_utf8(entry);
    if (!p) p = archive_entry_pathname(entry);
    copy_cstr_slice(p, out_path_ptr, out_path_cap, out_path_len);

    int64_t sz = archive_entry_size_is_set(entry) ? (int64_t)archive_entry_size(entry) : 0;
    if (out_size) *out_size = sz > 0 ? (uint64_t)sz : 0;

    unsigned int ftype = archive_entry_filetype(entry);
    if (out_is_dir) *out_is_dir = (ftype == AE_IFDIR) ? 1u : 0u;
    if (out_is_symlink) *out_is_symlink = (ftype == AE_IFLNK) ? 1u : 0u;

    if (ftype == AE_IFLNK) {
        const char *tgt = archive_entry_symlink_utf8(entry);
        if (!tgt) tgt = archive_entry_symlink(entry);
        copy_cstr_slice(tgt, out_link_ptr, out_link_cap, out_link_len);
    } else {
        if (out_link_len) *out_link_len = 0;
    }

    if (out_path_len && *out_path_len > (uint64_t)out_path_cap) {
        return CRIMSON_LA_TRUNC;
    }
    return CRIMSON_LA_OK;
}

int32_t crimson_la_format_name(
    uint64_t handle,
    uint8_t *out_buf_ptr,
    size_t out_buf_cap,
    uint64_t *out_len
) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r || !r->a) return CRIMSON_LA_ERROR;
    const char *name = archive_format_name(r->a);
    copy_cstr_slice(name ? name : "unknown", out_buf_ptr, out_buf_cap, out_len);
    return CRIMSON_LA_OK;
}

int32_t crimson_la_read_data_chunk(
    uint64_t handle,
    uint8_t *out_buf_ptr,
    size_t out_buf_cap,
    uint64_t *out_bytes_read
) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r || !r->a || !out_buf_ptr || out_buf_cap == 0) return CRIMSON_LA_ERROR;

    la_ssize_t n = archive_read_data(r->a, out_buf_ptr, out_buf_cap);
    if (n < 0) {
        record_err_buf(r->last_err, r->a);
        if (out_bytes_read) *out_bytes_read = 0;
        return CRIMSON_LA_ERROR;
    }
    if (out_bytes_read) *out_bytes_read = (uint64_t)n;
    return (n == 0) ? CRIMSON_LA_EOF : CRIMSON_LA_OK;
}

int32_t crimson_la_skip_data(uint64_t handle) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r || !r->a) return CRIMSON_LA_ERROR;
    int rc = archive_read_data_skip(r->a);
    if (rc != ARCHIVE_OK && rc != ARCHIVE_WARN) {
        record_err_buf(r->last_err, r->a);
        return CRIMSON_LA_ERROR;
    }
    return CRIMSON_LA_OK;
}

void crimson_la_close_read(uint64_t handle) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r) return;
    if (r->a) archive_read_free(r->a);
    free(r);
}

int32_t crimson_la_last_error(
    uint64_t handle,
    uint8_t *out_msg_ptr,
    size_t out_msg_cap,
    uint64_t *out_msg_len
) {
    crimson_la_reader *r = (crimson_la_reader *)(uintptr_t)handle;
    if (!r) {
        copy_cstr_slice("invalid handle", out_msg_ptr, out_msg_cap, out_msg_len);
        return CRIMSON_LA_ERROR;
    }
    copy_cstr_slice(r->last_err, out_msg_ptr, out_msg_cap, out_msg_len);
    return CRIMSON_LA_OK;
}

int32_t crimson_la_version_into(
    uint8_t *out_msg_ptr,
    size_t out_msg_cap,
    uint64_t *out_msg_len
) {
    copy_cstr_slice(archive_version_string(), out_msg_ptr, out_msg_cap, out_msg_len);
    return CRIMSON_LA_OK;
}

/* ---------------- Streaming Writer ---------------- */

uint64_t crimson_la_open_write(const uint8_t *path_ptr, size_t path_len, int32_t format_code) {
    char *cpath = dup_slice_cstr(path_ptr, path_len);
    if (!cpath) return 0;

    crimson_la_writer *w = (crimson_la_writer *)calloc(1, sizeof(crimson_la_writer));
    if (!w) {
        free(cpath);
        return 0;
    }
    w->a = archive_write_new();
    if (!w->a) {
        free(w);
        free(cpath);
        return 0;
    }

    int rc = ARCHIVE_OK;
    switch (format_code) {
        case CRIMSON_FMT_ZIP:
            rc = archive_write_set_format_zip(w->a);
            if (rc == ARCHIVE_OK) {
                archive_write_set_options(w->a, "zip:zip64");
            }
            break;
        case CRIMSON_FMT_TAR:
            rc = archive_write_set_format_pax_restricted(w->a);
            break;
        case CRIMSON_FMT_TAR_GZ:
            rc = archive_write_set_format_pax_restricted(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_gzip(w->a);
            break;
        case CRIMSON_FMT_TAR_ZST:
            rc = archive_write_set_format_pax_restricted(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_zstd(w->a);
            break;
        case CRIMSON_FMT_TAR_XZ:
            rc = archive_write_set_format_pax_restricted(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_xz(w->a);
            break;
        case CRIMSON_FMT_TAR_LZ4:
            rc = archive_write_set_format_pax_restricted(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_lz4(w->a);
            break;
        case CRIMSON_FMT_RAW_GZ:
            rc = archive_write_set_format_raw(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_gzip(w->a);
            break;
        case CRIMSON_FMT_RAW_XZ:
            rc = archive_write_set_format_raw(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_xz(w->a);
            break;
        case CRIMSON_FMT_RAW_LZ4:
            rc = archive_write_set_format_raw(w->a);
            if (rc == ARCHIVE_OK) rc = archive_write_add_filter_lz4(w->a);
            break;
        default:
            rc = ARCHIVE_FATAL;
            break;
    }

    if (rc == ARCHIVE_OK) {
        rc = archive_write_open_filename(w->a, cpath);
    }
    free(cpath);

    if (rc != ARCHIVE_OK) {
        archive_write_free(w->a);
        free(w);
        return 0;
    }
    return (uint64_t)(uintptr_t)w;
}

int32_t crimson_la_write_begin_entry(
    uint64_t handle,
    const uint8_t *entry_path_ptr,
    size_t entry_path_len,
    uint64_t size,
    uint8_t is_dir
) {
    crimson_la_writer *w = (crimson_la_writer *)(uintptr_t)handle;
    if (!w || !w->a) return CRIMSON_LA_ERROR;
    char *ep = dup_slice_cstr(entry_path_ptr, entry_path_len);
    if (!ep) return CRIMSON_LA_ERROR;

    if (w->entry) {
        archive_entry_free(w->entry);
        w->entry = NULL;
    }
    w->entry = archive_entry_new();
    if (!w->entry) {
        free(ep);
        return CRIMSON_LA_ERROR;
    }
    archive_entry_set_pathname(w->entry, ep);
    free(ep);
    archive_entry_set_size(w->entry, (la_int64_t)size);
    if (is_dir) {
        archive_entry_set_filetype(w->entry, AE_IFDIR);
        archive_entry_set_perm(w->entry, 0755);
    } else {
        archive_entry_set_filetype(w->entry, AE_IFREG);
        archive_entry_set_perm(w->entry, 0644);
    }
    int rc = archive_write_header(w->a, w->entry);
    if (rc != ARCHIVE_OK && rc != ARCHIVE_WARN) {
        record_err_buf(w->last_err, w->a);
        return CRIMSON_LA_ERROR;
    }
    return CRIMSON_LA_OK;
}

int32_t crimson_la_write_data_chunk(
    uint64_t handle,
    const uint8_t *data_ptr,
    size_t data_len
) {
    crimson_la_writer *w = (crimson_la_writer *)(uintptr_t)handle;
    if (!w || !w->a || (!data_ptr && data_len > 0)) return CRIMSON_LA_ERROR;
    if (data_len == 0) return CRIMSON_LA_OK;
    la_ssize_t written = archive_write_data(w->a, data_ptr, data_len);
    if (written < 0 || (size_t)written != data_len) {
        record_err_buf(w->last_err, w->a);
        return CRIMSON_LA_ERROR;
    }
    return CRIMSON_LA_OK;
}

int32_t crimson_la_write_end_entry(uint64_t handle) {
    crimson_la_writer *w = (crimson_la_writer *)(uintptr_t)handle;
    if (!w || !w->a) return CRIMSON_LA_ERROR;
    if (w->entry) {
        archive_entry_free(w->entry);
        w->entry = NULL;
    }
    return CRIMSON_LA_OK;
}

int32_t crimson_la_close_write(uint64_t handle) {
    crimson_la_writer *w = (crimson_la_writer *)(uintptr_t)handle;
    if (!w) return CRIMSON_LA_ERROR;
    int rc = ARCHIVE_OK;
    if (w->entry) {
        archive_entry_free(w->entry);
        w->entry = NULL;
    }
    if (w->a) {
        rc = archive_write_close(w->a);
        archive_write_free(w->a);
    }
    free(w);
    return (rc == ARCHIVE_OK || rc == ARCHIVE_WARN) ? CRIMSON_LA_OK : CRIMSON_LA_ERROR;
}

/* ---------------- Raw Single-Stream Decompress ---------------- */

int32_t crimson_la_decompress_raw_to_file(
    const uint8_t *in_path_ptr,
    size_t in_path_len,
    const uint8_t *out_path_ptr,
    size_t out_path_len,
    uint64_t cancel_handle,
    uint64_t progress_handle,
    uint64_t *out_bytes
) {
    char *in_path = dup_slice_cstr(in_path_ptr, in_path_len);
    char *out_path = dup_slice_cstr(out_path_ptr, out_path_len);
    if (!in_path || !out_path) {
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }

    struct archive *a = archive_read_new();
    if (!a) {
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }
    archive_read_support_filter_all(a);
    archive_read_support_format_raw(a);
    if (archive_read_open_filename(a, in_path, CRIMSON_CHUNK_BYTES) != ARCHIVE_OK) {
        archive_read_free(a);
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }

    struct archive_entry *entry = NULL;
    if (archive_read_next_header(a, &entry) != ARCHIVE_OK) {
        archive_read_free(a);
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }

    char tmp_path[4096];
    snprintf(tmp_path, sizeof(tmp_path), "%s.crimson.tmp", out_path);
    FILE *fp = fopen(tmp_path, "wb");
    if (!fp) {
        archive_read_free(a);
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }

    uint8_t *buf = (uint8_t *)malloc(CRIMSON_CHUNK_BYTES);
    if (!buf) {
        fclose(fp);
        remove(tmp_path);
        archive_read_free(a);
        free(in_path);
        free(out_path);
        return CRIMSON_LA_ERROR;
    }

    uint64_t total = 0;
    uint64_t chunks = 0;
    int32_t status = CRIMSON_LA_OK;
    for (;;) {
        if (cancel_handle && crimson_cancel_is_set(cancel_handle)) {
            status = CRIMSON_LA_TRUNC;
            break;
        }
        la_ssize_t n = archive_read_data(a, buf, CRIMSON_CHUNK_BYTES);
        if (n < 0) {
            status = CRIMSON_LA_ERROR;
            break;
        }
        if (n == 0) break;
        if (fwrite(buf, 1, (size_t)n, fp) != (size_t)n) {
            status = CRIMSON_LA_ERROR;
            break;
        }
        total += (uint64_t)n;
        chunks++;
        if (progress_handle) {
            crimson_progress_update(progress_handle, out_path_ptr, out_path_len, total, 0, total, chunks);
        }
    }

    free(buf);
    int close_rc = fclose(fp);
    archive_read_free(a);
    free(in_path);

    if (status == CRIMSON_LA_OK && close_rc == 0) {
        if (rename(tmp_path, out_path) != 0) {
            remove(tmp_path);
            status = CRIMSON_LA_ERROR;
        }
    } else {
        remove(tmp_path);
    }

    free(out_path);
    if (out_bytes) *out_bytes = total;
    return status;
}
