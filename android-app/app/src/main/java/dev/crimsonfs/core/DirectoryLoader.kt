package dev.crimsonfs.core

import dev.crimsonfs.storage.StandardStorageProvider
import dev.crimsonfs.storage.StorageGuards
import dev.crimsonfs.storage.StorageResult
import dev.crimsonfs.ui.model.FileUiItem
import dev.crimsonfs.ui.model.StorageSummaryUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DirectorySnapshot(
    val items: List<FileUiItem>,
    val storageSummary: StorageSummaryUi?,
    val errorMessage: String?,
)

/**
 * Loads, classifies, sorts, and pre-formats an entire directory strictly off the main thread
 * (`Dispatchers.IO`). Zero `listFiles()`, `StatFs`, JNI `classify()`, or string formatting ever
 * happens during Compose scroll/recomposition.
 */
object DirectoryLoader {
    suspend fun load(
        storage: StandardStorageProvider,
        dirPath: String,
    ): DirectorySnapshot = withContext(Dispatchers.IO) {
        val space = runCatching { StorageGuards.querySpace(dirPath) }.getOrNull()
        val summary = space?.let {
            val used = (it.totalBytes - it.availableBytes).coerceAtLeast(0L)
            val frac = if (it.totalBytes > 0L) (used.toFloat() / it.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
            val freeTxt = FileOps.formatBytes(it.availableBytes)
            val totalTxt = FileOps.formatBytes(it.totalBytes)
            StorageSummaryUi(
                availableBytes = it.availableBytes,
                totalBytes = it.totalBytes,
                usedFraction = frac,
                freeText = freeTxt,
                usedText = "${FileOps.formatBytes(used)} used",
                headerFreeText = "$freeTxt free of $totalTxt",
            )
        }

        when (val res = storage.list(dirPath)) {
            is StorageResult.Ok -> {
                val uiItems = res.value.map { raw ->
                    val kind = if (raw.isDirectory) FileKind.REGULAR_FILE else CrimsonNative.classify(raw.name)
                    val category = FileOps.classifyCategory(raw.name, raw.isDirectory, kind)
                    val sizeText = if (raw.isDirectory) "Folder" else FileOps.formatBytes(raw.sizeBytes)
                    val dateText = FileOps.formatShortDate(raw.lastModifiedMs)
                    val subtitle = if (dateText.isNotEmpty()) "$sizeText · $dateText" else sizeText
                    val browseable = !raw.isDirectory && FileOps.isArchiveBrowseable(kind)
                    FileUiItem(
                        name = raw.name,
                        path = raw.path,
                        isDirectory = raw.isDirectory,
                        sizeBytes = raw.sizeBytes,
                        lastModifiedMs = raw.lastModifiedMs,
                        canWrite = raw.canWrite,
                        sizeText = sizeText,
                        dateText = dateText,
                        subtitleText = subtitle,
                        kind = kind,
                        category = category,
                        showChevron = raw.isDirectory || browseable,
                        isArchiveBrowseable = browseable,
                        isWideBento = !raw.isDirectory && raw.sizeBytes >= 1_073_741_824L,
                    )
                }
                DirectorySnapshot(uiItems, summary, null)
            }
            is StorageResult.UnsupportedAccess -> DirectorySnapshot(emptyList(), summary, res.reason)
            is StorageResult.PermissionDenied -> DirectorySnapshot(emptyList(), summary, res.reason)
            is StorageResult.Failed -> DirectorySnapshot(emptyList(), summary, res.message)
        }
    }
}
