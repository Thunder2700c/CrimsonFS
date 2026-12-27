package dev.crimsonfs.storage

import java.io.InputStream
import java.io.OutputStream

data class StorageItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val canWrite: Boolean = true,
)

sealed class StorageResult<out T> {
    data class Ok<T>(val value: T) : StorageResult<T>()
    data class UnsupportedAccess(val path: String, val reason: String) : StorageResult<Nothing>()
    data class PermissionDenied(val path: String, val reason: String) : StorageResult<Nothing>()
    data class Failed(val message: String, val cause: Throwable? = null) : StorageResult<Nothing>()
}

/**
 * Unified storage abstraction separating Android storage realities (shared, SAF, Shizuku)
 * from Blood's archive orchestration engine.
 */
interface StorageProvider {
    val backendName: String
    fun isAvailable(): Boolean
    fun list(path: String): StorageResult<List<StorageItem>>
    fun exists(path: String): Boolean
    fun mkdirs(path: String): StorageResult<Unit>
    fun delete(path: String): StorageResult<Unit>
    fun rename(fromPath: String, toName: String): StorageResult<Unit>
    fun openRead(path: String): StorageResult<InputStream>
    fun openWrite(path: String): StorageResult<OutputStream>
}
