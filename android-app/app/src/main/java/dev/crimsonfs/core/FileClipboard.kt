package dev.crimsonfs.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ClipboardOp { COPY, CUT }

data class ClipboardEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
)

data class ClipboardState(
    val op: ClipboardOp,
    val sourceBackend: String,
    val items: List<ClipboardEntry>,
) {
    val count: Int get() = items.size
    val totalBytes: Long get() = items.sumOf { it.sizeBytes }
    val label: String get() = when (op) {
        ClipboardOp.COPY -> if (count == 1) "Copy 1 item" else "Copy $count items"
        ClipboardOp.CUT -> if (count == 1) "Move 1 item" else "Move $count items"
    }
    val pasteLabel: String get() = when (op) {
        ClipboardOp.COPY -> "Paste Here"
        ClipboardOp.CUT -> "Move Here"
    }
}

/**
 * Persistent in-memory clipboard surviving folder navigation, bookmarks, and storage backends.
 */
object FileClipboard {
    private val _state = MutableStateFlow<ClipboardState?>(null)
    val state: StateFlow<ClipboardState?> = _state

    fun setCopy(items: List<ClipboardEntry>, sourceBackend: String = "Standard") {
        if (items.isEmpty()) return
        _state.value = ClipboardState(ClipboardOp.COPY, sourceBackend, items.distinctBy { it.path })
    }

    fun setCut(items: List<ClipboardEntry>, sourceBackend: String = "Standard") {
        if (items.isEmpty()) return
        _state.value = ClipboardState(ClipboardOp.CUT, sourceBackend, items.distinctBy { it.path })
    }

    fun removeItem(path: String) {
        val cur = _state.value ?: return
        val remaining = cur.items.filterNot { it.path == path }
        _state.value = if (remaining.isEmpty()) null else cur.copy(items = remaining)
    }

    fun clear() {
        _state.value = null
    }
}
