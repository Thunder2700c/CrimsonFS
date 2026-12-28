#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include "crimson_core.h"

static jbyte *pin_bytes(JNIEnv *env, jbyteArray arr, jsize *out_len) {
    if (!arr) return NULL;
    *out_len = (*env)->GetArrayLength(env, arr);
    return (*env)->GetByteArrayElements(env, arr, NULL);
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeClassifyPath(
    JNIEnv *env, jobject thiz, jbyteArray pathUtf8
) {
    (void)thiz;
    jsize len = 0;
    jbyte *ptr = pin_bytes(env, pathUtf8, &len);
    if (!ptr) return -7;
    blood_thread_enter();
    int32_t kind = crimson_classify_path((const uint8_t *)ptr, (size_t)len);
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, pathUtf8, ptr, JNI_ABORT);
    return (trap != 0) ? (-200 - trap) : kind;
}

JNIEXPORT jlong JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeCancelCreate(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    return (jlong)crimson_core_cancel_create();
}

JNIEXPORT void JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeCancelSet(
    JNIEnv *env, jobject thiz, jlong handle, jboolean cancelled
) {
    (void)env; (void)thiz;
    crimson_core_cancel_set((uint64_t)handle, cancelled ? 1 : 0);
}

JNIEXPORT void JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeCancelDestroy(
    JNIEnv *env, jobject thiz, jlong handle
) {
    (void)env; (void)thiz;
    crimson_core_cancel_destroy((uint64_t)handle);
}

JNIEXPORT jlong JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeProgressCreate(JNIEnv *env, jobject thiz) {
    (void)env; (void)thiz;
    return (jlong)crimson_core_progress_create();
}

JNIEXPORT jstring JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeProgressRead(
    JNIEnv *env, jobject thiz, jlong handle, jlongArray outStats
) {
    (void)thiz;
    uint8_t path_buf[1024];
    uint64_t path_len = 0, entry_bytes = 0, entry_total = 0, total_bytes = 0, chunks = 0;
    int32_t rc = crimson_core_progress_read(
        (uint64_t)handle,
        path_buf, sizeof(path_buf) - 1, &path_len,
        &entry_bytes, &entry_total, &total_bytes, &chunks
    );
    if (rc != 0) return NULL;
    if (outStats && (*env)->GetArrayLength(env, outStats) >= 4) {
        jlong vals[4] = { (jlong)entry_bytes, (jlong)entry_total, (jlong)total_bytes, (jlong)chunks };
        (*env)->SetLongArrayRegion(env, outStats, 0, 4, vals);
    }
    if (path_len >= sizeof(path_buf)) path_len = sizeof(path_buf) - 1;
    path_buf[path_len] = '\0';
    return (*env)->NewStringUTF(env, (const char *)path_buf);
}

JNIEXPORT void JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeProgressDestroy(
    JNIEnv *env, jobject thiz, jlong handle
) {
    (void)env; (void)thiz;
    crimson_core_progress_destroy((uint64_t)handle);
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamInspect(
    JNIEnv *env, jobject thiz, jbyteArray archivePathUtf8, jlongArray outStats
) {
    (void)thiz;
    jsize len = 0;
    jbyte *ptr = pin_bytes(env, archivePathUtf8, &len);
    if (!ptr) return -7;
    blood_thread_enter();
    uint64_t entries = 0, total = 0, largest = 0;
    uint8_t over4g = 0;
    int32_t rc = crimson_stream_inspect(
        (const uint8_t *)ptr, (size_t)len,
        &entries, &total, &largest, &over4g
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
    if (outStats && (*env)->GetArrayLength(env, outStats) >= 4) {
        jlong vals[4] = { (jlong)entries, (jlong)total, (jlong)largest, (jlong)over4g };
        (*env)->SetLongArrayRegion(env, outStats, 0, 4, vals);
    }
    return (trap != 0) ? (-200 - trap) : rc;
}

JNIEXPORT jstring JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamListJson(
    JNIEnv *env, jobject thiz, jbyteArray archivePathUtf8
) {
    (void)thiz;
    jsize len = 0;
    jbyte *ptr = pin_bytes(env, archivePathUtf8, &len);
    if (!ptr) return NULL;
    size_t cap = 65536;
    uint8_t *buf = (uint8_t *)malloc(cap);
    if (!buf) {
        (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
        return NULL;
    }
    blood_thread_enter();
    uint64_t needed = 0;
    int32_t rc = crimson_stream_list_json((const uint8_t *)ptr, (size_t)len, buf, cap - 1, &needed);
    /* Bound legacy full-list JSON at 4 MiB; large archives use nativeStreamListPageJson. */
    if (rc == -10 && needed > 0 && needed <= (4u * 1024u * 1024u)) {
        uint8_t *grown = (uint8_t *)realloc(buf, (size_t)needed + 1);
        if (grown) {
            buf = grown;
            cap = (size_t)needed + 1;
            rc = crimson_stream_list_json((const uint8_t *)ptr, (size_t)len, buf, (size_t)needed, &needed);
        }
    }
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
    jstring res = NULL;
    if (rc == 0 && trap == 0 && needed < cap) {
        buf[needed] = '\0';
        res = (*env)->NewStringUTF(env, (const char *)buf);
    }
    free(buf);
    return res;
}

JNIEXPORT jstring JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamListPageJson(
    JNIEnv *env, jobject thiz, jbyteArray archivePathUtf8, jlong offset, jlong limit
) {
    (void)thiz;
    jsize len = 0;
    jbyte *ptr = pin_bytes(env, archivePathUtf8, &len);
    if (!ptr) return NULL;
    const size_t cap = 2u * 1024u * 1024u; /* Fixed 2 MiB ceiling: zero OOM risk on huge archives. */
    uint8_t *buf = (uint8_t *)malloc(cap);
    if (!buf) {
        (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
        return NULL;
    }
    uint64_t safe_offset = offset > 0 ? (uint64_t)offset : 0u;
    uint64_t safe_limit = limit > 0 ? (uint64_t)limit : 1000u;
    blood_thread_enter();
    uint64_t written = 0;
    int32_t rc = crimson_stream_list_page_json(
        (const uint8_t *)ptr, (size_t)len,
        safe_offset, safe_limit,
        buf, cap - 1, &written
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
    jstring res = NULL;
    if (rc == 0 && trap == 0 && written < cap) {
        buf[written] = '\0';
        res = (*env)->NewStringUTF(env, (const char *)buf);
    }
    free(buf);
    return res;
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamTestArchive(
    JNIEnv *env, jobject thiz, jbyteArray archivePathUtf8, jlong cancelHandle, jlongArray outBytes
) {
    (void)thiz;
    jsize len = 0;
    jbyte *ptr = pin_bytes(env, archivePathUtf8, &len);
    if (!ptr) return -7;
    blood_thread_enter();
    uint64_t tested = 0;
    int32_t rc = crimson_stream_test_archive((const uint8_t *)ptr, (size_t)len, (uint64_t)cancelHandle, &tested);
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
    if (outBytes && (*env)->GetArrayLength(env, outBytes) >= 1) {
        jlong v = (jlong)tested;
        (*env)->SetLongArrayRegion(env, outBytes, 0, 1, &v);
    }
    return (trap != 0) ? (-200 - trap) : rc;
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamExtract(
    JNIEnv *env,
    jobject thiz,
    jbyteArray archivePathUtf8,
    jbyteArray destDirUtf8,
    jint policyCode,
    jlong cancelHandle,
    jlong progressHandle,
    jlongArray outStats
) {
    (void)thiz;
    jsize al = 0, dl = 0;
    jbyte *ap = pin_bytes(env, archivePathUtf8, &al);
    jbyte *dp = pin_bytes(env, destDirUtf8, &dl);
    if (!ap || !dp) {
        if (ap) (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ap, JNI_ABORT);
        if (dp) (*env)->ReleaseByteArrayElements(env, destDirUtf8, dp, JNI_ABORT);
        return -7;
    }
    blood_thread_enter();
    uint64_t files = 0, bytes = 0, chunks = 0;
    int32_t rc = crimson_stream_extract_with_handles(
        (const uint8_t *)ap, (size_t)al,
        (const uint8_t *)dp, (size_t)dl,
        (int32_t)policyCode,
        (uint64_t)cancelHandle,
        (uint64_t)progressHandle,
        &files, &bytes, &chunks
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, destDirUtf8, dp, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ap, JNI_ABORT);
    if (outStats && (*env)->GetArrayLength(env, outStats) >= 3) {
        jlong vals[3] = { (jlong)files, (jlong)bytes, (jlong)chunks };
        (*env)->SetLongArrayRegion(env, outStats, 0, 3, vals);
    }
    return (trap != 0) ? (-200 - trap) : rc;
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamCreateArchive(
    JNIEnv *env,
    jobject thiz,
    jbyteArray outPathUtf8,
    jint formatCode,
    jbyteArray manifestUtf8,
    jlong cancelHandle,
    jlong progressHandle,
    jlongArray outBytes
) {
    (void)thiz;
    jsize ol = 0, ml = 0;
    jbyte *op = pin_bytes(env, outPathUtf8, &ol);
    jbyte *mp = pin_bytes(env, manifestUtf8, &ml);
    if (!op || !mp) {
        if (op) (*env)->ReleaseByteArrayElements(env, outPathUtf8, op, JNI_ABORT);
        if (mp) (*env)->ReleaseByteArrayElements(env, manifestUtf8, mp, JNI_ABORT);
        return -7;
    }
    blood_thread_enter();
    uint64_t bytes = 0;
    int32_t rc = crimson_stream_create_archive(
        (const uint8_t *)op, (size_t)ol,
        (int32_t)formatCode,
        (const uint8_t *)mp, (size_t)ml,
        (uint64_t)cancelHandle,
        (uint64_t)progressHandle,
        &bytes
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    (*env)->ReleaseByteArrayElements(env, manifestUtf8, mp, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, outPathUtf8, op, JNI_ABORT);
    if (outBytes && (*env)->GetArrayLength(env, outBytes) >= 1) {
        jlong v = (jlong)bytes;
        (*env)->SetLongArrayRegion(env, outBytes, 0, 1, &v);
    }
    return (trap != 0) ? (-200 - trap) : rc;
}
