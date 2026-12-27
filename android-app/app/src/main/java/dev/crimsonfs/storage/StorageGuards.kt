package dev.crimsonfs.storage

import android.os.StatFs
import java.io.File

data class StorageSpaceInfo(
    val availableBytes: Long,
    val totalBytes: Long,
)

data class PreflightCheck(
    val ok: Boolean,
    val message: String? = null,
)

object StorageGuards {
    const val FAT32_MAX_FILE_BYTES: Long = 4_294_967_295L // 4 GiB - 1

    fun querySpace(path: String): StorageSpaceInfo {
        val target = File(path).let { if (it.exists()) it else it.parentFile ?: it }
        val stat = StatFs(target.absolutePath)
        return StorageSpaceInfo(
            availableBytes = stat.availableBytes,
            totalBytes = stat.totalBytes,
        )
    }

    /**
     * Pre-flight free space check and FAT32 4 GiB single-file warning before extracting
     * multi-gigabyte archives.
     */
    fun checkBeforeExtract(
        destDir: String,
        requiredBytes: Long,
        hasEntryOver4GiB: Boolean,
        likelyFat32: Boolean = false,
    ): PreflightCheck {
        if (hasEntryOver4GiB && likelyFat32) {
            return PreflightCheck(
                ok = false,
                message = "This archive contains a file larger than 4 GB, which cannot be saved on a FAT32 SD card. Extract to internal storage or an exFAT drive.",
            )
        }
        val space = querySpace(destDir)
        if (requiredBytes > 0L && space.availableBytes < requiredBytes) {
            val needGb = "%.1f".format(requiredBytes / 1_073_741_824.0)
            val freeGb = "%.1f".format(space.availableBytes / 1_073_741_824.0)
            return PreflightCheck(
                ok = false,
                message = "Not enough free space ($freeGb GB available, $needGb GB needed).",
            )
        }
        return PreflightCheck(ok = true)
    }
}
