package dev.crimsonfs.ui.model

import androidx.compose.runtime.Immutable
import dev.crimsonfs.core.FileCategory
import dev.crimsonfs.core.FileKind

/**
 * Immutable UI row model computed strictly off the main thread (`Dispatchers.IO` / `Default`)
 * so Compose LazyColumn/LazyVerticalGrid can skip recomposition at 60/120 Hz.
 */
@Immutable
data class FileUiItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val canWrite: Boolean,
    val sizeText: String,
    val dateText: String,
    val subtitleText: String,
    val kind: FileKind,
    val category: FileCategory,
    val showChevron: Boolean,
    val isArchiveBrowseable: Boolean,
    val isWideBento: Boolean,
) {
    val contentType: Int get() = category.contentType
}

@Immutable
data class StorageSummaryUi(
    val availableBytes: Long,
    val totalBytes: Long,
    val usedFraction: Float,
    val freeText: String,
    val usedText: String,
    val headerFreeText: String,
)
