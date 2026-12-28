package dev.crimsonfs.core

import android.content.Context
import dev.crimsonfs.service.ArchiveTransferService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

data class ConflictPrompt(
    val sourceName: String,
    val destPath: String,
)

data class ConflictDecision(
    val policy: ConflictPolicy,
    val applyToAll: Boolean,
)

data class TransferJobState(
    val active: Boolean = false,
    val title: String = "",
    val currentFile: String = "",
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val elapsedSec: Long = 0L,
    val statusText: String = "Idle",
    val isError: Boolean = false,
)

/**
 * Coordinates background transfers, live progress, interactive conflict prompts,
 * and directory refresh signals between `ArchiveTransferService` and Compose UI.
 */
object TransferManager {
    private val _jobState = MutableStateFlow(TransferJobState())
    val jobState: StateFlow<TransferJobState> = _jobState

    private val _conflictPrompt = MutableStateFlow<ConflictPrompt?>(null)
    val conflictPrompt: StateFlow<ConflictPrompt?> = _conflictPrompt

    private val _refreshSignal = MutableStateFlow(0)
    val refreshSignal: StateFlow<Int> = _refreshSignal

    @Volatile
    private var pendingDecision: CompletableDeferred<ConflictDecision>? = null

    fun updateJob(state: TransferJobState) {
        _jobState.value = state
    }

    fun bumpRefresh() {
        _refreshSignal.value = _refreshSignal.value + 1
    }

    suspend fun awaitConflictDecision(sourceName: String, destPath: String): ConflictDecision {
        val deferred = CompletableDeferred<ConflictDecision>()
        pendingDecision = deferred
        _conflictPrompt.value = ConflictPrompt(sourceName, destPath)
        return try {
            deferred.await()
        } finally {
            _conflictPrompt.value = null
            pendingDecision = null
        }
    }

    fun resolveConflict(policy: ConflictPolicy, applyToAll: Boolean) {
        pendingDecision?.complete(ConflictDecision(policy, applyToAll))
    }

    fun startExtract(context: Context, archivePath: String, destDir: String, policy: ConflictPolicy) {
        ArchiveTransferService.enqueueExtract(context, archivePath, destDir, policy)
    }

    fun startTestArchive(context: Context, archivePath: String) {
        ArchiveTransferService.enqueueTestArchive(context, archivePath)
    }

    fun startCreateArchive(
        context: Context,
        outPath: String,
        format: OutputFormat,
        sources: List<File>,
    ) {
        ArchiveTransferService.enqueueCreateArchive(context, outPath, format, sources)
    }

    fun startPasteFromClipboard(context: Context, destDir: String): String? {
        val clip = FileClipboard.state.value ?: return "Clipboard is empty."
        for (entry in clip.items) {
            if (entry.isDirectory && FileOps.isSameOrDescendant(entry.path, destDir)) {
                return "Cannot ${if (clip.op == ClipboardOp.CUT) "move" else "copy"} '${entry.name}' into itself or a subfolder."
            }
        }
        val paths = ArrayList(clip.items.map { it.path })
        if (clip.op == ClipboardOp.CUT) {
            ArchiveTransferService.enqueueMove(context, paths, destDir)
        } else {
            ArchiveTransferService.enqueueCopy(context, paths, destDir)
        }
        return null
    }

    fun cancelActive(context: Context) {
        pendingDecision?.complete(ConflictDecision(ConflictPolicy.ABORT, false))
        ArchiveTransferService.requestCancel(context)
    }
}
