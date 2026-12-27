#include <jni.h>
#include <stdint.h>
#include "crimson_core.h"

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeClassifyPath(
    JNIEnv *env,
    jobject thiz,
    jbyteArray pathUtf8
) {
    (void)thiz;
    if (!pathUtf8) return -7;
    jsize len = (*env)->GetArrayLength(env, pathUtf8);
    jbyte *ptr = (*env)->GetByteArrayElements(env, pathUtf8, NULL);
    if (!ptr) return -6;

    blood_thread_enter();
    int32_t kind = crimson_classify_path((const uint8_t *)ptr, (size_t)len);
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();

    (*env)->ReleaseByteArrayElements(env, pathUtf8, ptr, JNI_ABORT);
    return (trap != 0) ? (-200 - trap) : kind;
}

JNIEXPORT jlong JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamListCount(
    JNIEnv *env,
    jobject thiz,
    jbyteArray archivePathUtf8
) {
    (void)thiz;
    if (!archivePathUtf8) return -7L;
    jsize len = (*env)->GetArrayLength(env, archivePathUtf8);
    jbyte *ptr = (*env)->GetByteArrayElements(env, archivePathUtf8, NULL);
    if (!ptr) return -6L;

    blood_thread_enter();
    uint64_t count = 0;
    int32_t rc = crimson_stream_list_count((const uint8_t *)ptr, (size_t)len, &count);
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();

    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, ptr, JNI_ABORT);
    if (trap != 0) return -200L - (jlong)trap;
    if (rc != 0) return (jlong)rc;
    return (jlong)count;
}

JNIEXPORT jint JNICALL
Java_dev_crimsonfs_core_CrimsonNative_nativeStreamExtractAll(
    JNIEnv *env,
    jobject thiz,
    jbyteArray archivePathUtf8,
    jbyteArray destDirUtf8,
    jint policyCode,
    jlongArray outStats
) {
    (void)thiz;
    if (!archivePathUtf8 || !destDirUtf8) return -7;
    jsize arch_len = (*env)->GetArrayLength(env, archivePathUtf8);
    jbyte *arch_ptr = (*env)->GetByteArrayElements(env, archivePathUtf8, NULL);
    jsize dest_len = (*env)->GetArrayLength(env, destDirUtf8);
    jbyte *dest_ptr = (*env)->GetByteArrayElements(env, destDirUtf8, NULL);
    if (!arch_ptr || !dest_ptr) {
        if (arch_ptr) (*env)->ReleaseByteArrayElements(env, archivePathUtf8, arch_ptr, JNI_ABORT);
        if (dest_ptr) (*env)->ReleaseByteArrayElements(env, destDirUtf8, dest_ptr, JNI_ABORT);
        return -6;
    }

    blood_thread_enter();
    uint64_t files = 0, bytes = 0, chunks = 0;
    int32_t rc = crimson_stream_extract_all(
        (const uint8_t *)arch_ptr, (size_t)arch_len,
        (const uint8_t *)dest_ptr, (size_t)dest_len,
        (int32_t)policyCode,
        &files, &bytes, &chunks
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();

    (*env)->ReleaseByteArrayElements(env, destDirUtf8, dest_ptr, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, archivePathUtf8, arch_ptr, JNI_ABORT);

    if (outStats && (*env)->GetArrayLength(env, outStats) >= 3) {
        jlong vals[3] = { (jlong)files, (jlong)bytes, (jlong)chunks };
        (*env)->SetLongArrayRegion(env, outStats, 0, 3, vals);
    }
    return (trap != 0) ? (-200 - trap) : rc;
}
