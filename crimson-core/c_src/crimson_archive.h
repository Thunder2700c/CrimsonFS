#ifndef CRIMSON_ARCHIVE_H
#define CRIMSON_ARCHIVE_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Fixed streaming buffer size: 256 KiB (flat RAM usage even on 100 GB+ archives). */
#define CRIMSON_CHUNK_BYTES (256u * 1024u)

/* Maximum single-file size on FAT32 filesystems (4 GiB - 1 byte). */
#define CRIMSON_FAT32_MAX_BYTES 4294967295ULL

/* Return codes for reader/writer operations. */
#define CRIMSON_LA_OK      0
#define CRIMSON_LA_EOF     1
#define CRIMSON_LA_ERROR  -1
#define CRIMSON_LA_TRUNC  -2

/* Output archive format codes for crimson_la_open_write. */
#define CRIMSON_FMT_ZIP     0
#define CRIMSON_FMT_TAR     1
#define CRIMSON_FMT_TAR_GZ  2
#define CRIMSON_FMT_TAR_ZST 3
#define CRIMSON_FMT_TAR_XZ  4
#define CRIMSON_FMT_TAR_LZ4 5
#define CRIMSON_FMT_RAW_GZ  6
#define CRIMSON_FMT_RAW_XZ  7
#define CRIMSON_FMT_RAW_LZ4 8

/* Cross-thread atomic cancel token (for Android Foreground Service). */
uint64_t crimson_cancel_create(void);
void crimson_cancel_set(uint64_t handle, int32_t cancelled);
int32_t crimson_cancel_is_set(uint64_t handle);
void crimson_cancel_destroy(uint64_t handle);

/* Thread-safe live progress snapshot polled by Android UI / Notification. */
uint64_t crimson_progress_create(void);
void crimson_progress_update(
    uint64_t handle,
    const uint8_t *path_ptr,
    size_t path_len,
    uint64_t entry_bytes,
    uint64_t entry_total,
    uint64_t total_bytes,
    uint64_t chunks_read
);
int32_t crimson_progress_read(
    uint64_t handle,
    uint8_t *out_path_ptr,
    size_t out_path_cap,
    uint64_t *out_path_len,
    uint64_t *out_entry_bytes,
    uint64_t *out_entry_total,
    uint64_t *out_total_bytes,
    uint64_t *out_chunks_read
);
void crimson_progress_destroy(uint64_t handle);

/* Streaming reader (ZIP/ZIP64, TAR, TAR.GZ, TAR.ZST, TAR.XZ, TAR.LZ4, 7z, ISO). */
uint64_t crimson_la_open_read(const uint8_t *path_ptr, size_t path_len, uint64_t block_size);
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
);
int32_t crimson_la_format_name(
    uint64_t handle,
    uint8_t *out_buf_ptr,
    size_t out_buf_cap,
    uint64_t *out_len
);
int32_t crimson_la_read_data_chunk(
    uint64_t handle,
    uint8_t *out_buf_ptr,
    size_t out_buf_cap,
    uint64_t *out_bytes_read
);
int32_t crimson_la_skip_data(uint64_t handle);
void crimson_la_close_read(uint64_t handle);
int32_t crimson_la_last_error(
    uint64_t handle,
    uint8_t *out_msg_ptr,
    size_t out_msg_cap,
    uint64_t *out_msg_len
);
int32_t crimson_la_version_into(
    uint8_t *out_msg_ptr,
    size_t out_msg_cap,
    uint64_t *out_msg_len
);

/* Streaming writer (ZIP64, TAR, TAR.GZ, TAR.ZST, TAR.XZ, TAR.LZ4, raw GZ/XZ/LZ4). */
uint64_t crimson_la_open_write(const uint8_t *path_ptr, size_t path_len, int32_t format_code);
int32_t crimson_la_write_begin_entry(
    uint64_t handle,
    const uint8_t *entry_path_ptr,
    size_t entry_path_len,
    uint64_t size,
    uint8_t is_dir
);
int32_t crimson_la_write_data_chunk(
    uint64_t handle,
    const uint8_t *data_ptr,
    size_t data_len
);
int32_t crimson_la_write_end_entry(uint64_t handle);
int32_t crimson_la_close_write(uint64_t handle);

/* Single-stream codec helper (used by verify/raw GZIP/XZ/LZ4). */
int32_t crimson_la_decompress_raw_to_file(
    const uint8_t *in_path_ptr,
    size_t in_path_len,
    const uint8_t *out_path_ptr,
    size_t out_path_len,
    uint64_t cancel_handle,
    uint64_t progress_handle,
    uint64_t *out_bytes
);

#ifdef __cplusplus
}
#endif

#endif /* CRIMSON_ARCHIVE_H */
