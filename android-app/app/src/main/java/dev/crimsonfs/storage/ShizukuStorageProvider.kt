package dev.crimsonfs.storage

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.InputStream
import java.io.OutputStream

/**
 * Optional privileged storage backend via Shizuku (`dev.rikka.shizuku`, 100% FOSS).
 * Always performs explicit runtime binder, version, and permission checks and returns
 * honest `UnsupportedAccess` / `PermissionDenied` states when unavailable.
 */
class ShizukuStorageProvider : StorageProvider {
    override val backendName: String = "Shizuku"

    enum class Status { READY, NOT_RUNNING, PERMISSION_REQUIRED, UNSUPPORTED }

    fun checkStatus(): Status = try {
        if (!Shizuku.pingBinder()) {
            Status.NOT_RUNNING
        } else if (Shizuku.isPreV11()) {
            Status.UNSUPPORTED
        } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            Status.READY
        } else {
            Status.PERMISSION_REQUIRED
        }
    } catch (_: Throwable) {
        Status.NOT_RUNNING
    }

    override fun isAvailable(): Boolean = checkStatus() == Status.READY

    fun requestPermission(requestCode: Int = 4042) {
        if (checkStatus() == Status.PERMISSION_REQUIRED) {
            Shizuku.requestPermission(requestCode)
        }
    }

    private fun guard(path: String): StorageResult.UnsupportedAccess? = when (checkStatus()) {
        Status.READY -> null
        Status.NOT_RUNNING -> StorageResult.UnsupportedAccess(
            path,
            "Shizuku service is not running. Start Shizuku to access protected /Android/data or /Android/obb folders.",
        )
        Status.PERMISSION_REQUIRED -> StorageResult.UnsupportedAccess(
            path,
            "Shizuku permission has not been granted to CrimsonFS yet.",
        )
        Status.UNSUPPORTED -> StorageResult.UnsupportedAccess(
            path,
            "Installed Shizuku version is too old (v11+ required).",
        )
    }

    override fun list(path: String): StorageResult<List<StorageItem>> {
        guard(path)?.let { return it }
        return StorageResult.UnsupportedAccess(
            path,
            "Shizuku binder is ready. Connect a Shizuku UserService file helper on-device to execute privileged directory listing.",
        )
    }

    override fun exists(path: String): Boolean = false

    override fun mkdirs(path: String): StorageResult<Unit> =
        guard(path) ?: StorageResult.UnsupportedAccess(path, "Requires active Shizuku UserService.")

    override fun delete(path: String): StorageResult<Unit> =
        guard(path) ?: StorageResult.UnsupportedAccess(path, "Requires active Shizuku UserService.")

    override fun rename(fromPath: String, toName: String): StorageResult<Unit> =
        guard(fromPath) ?: StorageResult.UnsupportedAccess(fromPath, "Requires active Shizuku UserService.")

    override fun openRead(path: String): StorageResult<InputStream> =
        guard(path) ?: StorageResult.UnsupportedAccess(path, "Requires active Shizuku UserService.")

    override fun openWrite(path: String): StorageResult<OutputStream> =
        guard(path) ?: StorageResult.UnsupportedAccess(path, "Requires active Shizuku UserService.")
}
