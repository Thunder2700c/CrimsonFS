package dev.crimsonfs.storage

import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Direct filesystem backend for accessible shared storage (`MANAGE_EXTERNAL_STORAGE` when granted).
 * Honestly reports `UnsupportedAccess` / `PermissionDenied` for OS-protected `/Android/data`
 * and `/Android/obb` folders on Android 11-16 instead of failing silently.
 */
class StandardStorageProvider : StorageProvider {
    override val backendName: String = "Standard"

    override fun isAvailable(): Boolean = true

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    private fun isProtectedAndroidDir(path: String): Boolean {
        val norm = path.replace('\\', '/')
        return (norm.contains("/Android/data") || norm.contains("/Android/obb")) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }

    override fun list(path: String): StorageResult<List<StorageItem>> {
        if (!hasAllFilesAccess() && path.startsWith(Environment.getExternalStorageDirectory().absolutePath)) {
            return StorageResult.PermissionDenied(
                path,
                "Grant 'All files access' in Settings to browse shared storage.",
            )
        }
        val dir = File(path)
        if (!dir.exists()) return StorageResult.Failed("Folder does not exist: $path")
        val children = dir.listFiles()
        if (children == null) {
            return if (isProtectedAndroidDir(path)) {
                StorageResult.UnsupportedAccess(
                    path,
                    "Android ${Build.VERSION.RELEASE} restricts direct access here. Use SAF (if supported) or Shizuku.",
                )
            } else {
                StorageResult.PermissionDenied(path, "Cannot read folder: $path")
            }
        }
        val items = children.map { f ->
            StorageItem(
                name = f.name,
                path = f.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isFile) f.length() else 0L,
                lastModifiedMs = f.lastModified(),
                canWrite = f.canWrite(),
            )
        }.sortedWith(compareByDescending<StorageItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        return StorageResult.Ok(items)
    }

    override fun exists(path: String): Boolean = File(path).exists()

    override fun mkdirs(path: String): StorageResult<Unit> {
        val d = File(path)
        return if (d.exists() || d.mkdirs()) StorageResult.Ok(Unit)
        else StorageResult.PermissionDenied(path, "Could not create folder")
    }

    override fun delete(path: String): StorageResult<Unit> {
        val f = File(path)
        return if (!f.exists() || f.deleteRecursively()) StorageResult.Ok(Unit)
        else StorageResult.PermissionDenied(path, "Could not delete $path")
    }

    override fun rename(fromPath: String, toName: String): StorageResult<Unit> {
        val src = File(fromPath)
        val dst = File(src.parentFile, toName)
        return if (src.renameTo(dst)) StorageResult.Ok(Unit)
        else StorageResult.Failed("Rename failed for $fromPath")
    }

    override fun openRead(path: String): StorageResult<InputStream> = try {
        StorageResult.Ok(FileInputStream(File(path)))
    } catch (e: SecurityException) {
        StorageResult.PermissionDenied(path, e.message ?: "Read denied")
    } catch (e: Exception) {
        StorageResult.Failed(e.message ?: "Open read failed", e)
    }

    override fun openWrite(path: String): StorageResult<OutputStream> = try {
        StorageResult.Ok(FileOutputStream(File(path)))
    } catch (e: SecurityException) {
        StorageResult.PermissionDenied(path, e.message ?: "Write denied")
    } catch (e: Exception) {
        StorageResult.Failed(e.message ?: "Open write failed", e)
    }
}
