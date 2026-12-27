package dev.crimsonfs.core

import dev.crimsonfs.storage.StandardStorageProvider
import dev.crimsonfs.storage.StorageGuards
import dev.crimsonfs.storage.StorageResult
import dev.crimsonfs.ui.model.FileUiItem
import dev.crimsonfs.ui.model.StorageSummaryUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class DirectorySnapshot(
    val items: List<FileUiItem>,
    val storageSummary: StorageSummaryUi?,
    val errorMessage: String?,
)

/**
 * Loads, filters, sorts, classifies, and caches directory snapshots strictly off the main thread.
 * Returning from a subfolder renders the cached snapshot instantly on frame 1 while refreshing.
 */
object DirectoryLoader {
    private val cache = ConcurrentHashMap<String, List<FileUiItem>>()

    @Volatile
    private var cachedSpace: StorageSummaryUi? = null

    fun peek(dirPath: String, prefs: BrowserPrefs): List<FileUiItem>? {
        val raw = cache[dirPath] ?: return null
        return applyPrefs(raw, prefs)
    }

    fun peekSpace(): StorageSummaryUi? = cachedSpace

    fun invalidate(dirPath: String? = null) {
        if (dirPath == null) cache.clear() else cache.remove(dirPath)
    }

    fun applyPrefs(items: List<FileUiItem>, prefs: BrowserPrefs): List<FileUiItem> {
        val visible = if (prefs.showHidden) items else items.filterNot { it.name.startsWith(".") }
        val comp = when (prefs.sortMode) {
            SortMode.NAME -> compareBy<FileUiItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.SIZE -> compareBy<FileUiItem> { it.sizeBytes }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.DATE -> compareBy<FileUiItem> { it.lastModifiedMs }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.TYPE -> compareBy<FileUiItem> { FileOps.splitStemAndExt(it.name).ext.lowercase() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val ordered = if (prefs.ascending) comp else comp.reversed()
        return visible.sortedWith(compareByDescending<FileUiItem> { it.isDirectory }.then(ordered))
    }

    suspend fun load(
        storage: StandardStorageProvider,
        dirPath: String,
        prefs: BrowserPrefs,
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
        if (summary != null) cachedSpace = summary

        when (val res = storage.list(dirPath)) {
            is StorageResult.Ok -> {
                val allUi = res.value.map { raw ->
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
                cache[dirPath] = allUi
                DirectorySnapshot(applyPrefs(allUi, prefs), summary ?: cachedSpace, null)
            }
            is StorageResult.UnsupportedAccess -> DirectorySnapshot(emptyList(), summary ?: cachedSpace, res.reason)
            is StorageResult.PermissionDenied -> DirectorySnapshot(emptyList(), summary ?: cachedSpace, res.reason)
            is StorageResult.Failed -> DirectorySnapshot(emptyList(), summary ?: cachedSpace, res.message)
        }
    }
}
