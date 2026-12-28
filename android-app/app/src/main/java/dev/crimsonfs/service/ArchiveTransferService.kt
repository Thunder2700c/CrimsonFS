package dev.crimsonfs.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.crimsonfs.R
import dev.crimsonfs.core.AppSettingsStore
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.core.DirectoryLoader
import dev.crimsonfs.core.FileClipboard
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.OutputFormat
import dev.crimsonfs.core.TransferJobState
import dev.crimsonfs.core.TransferManager
import dev.crimsonfs.storage.StorageGuards
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated `FOREGROUND_SERVICE_DATA_SYNC` service handling:
 * - Streaming archive extraction (2 GB - 100 GB+ via Blood + libarchive)
 * - Streaming archive creation (`ZIP64`, `TAR`, `TAR.GZ`, `TAR.ZST`, `TAR.XZ`, `TAR.LZ4`)
 * - Streaming Copy & Move (fixed 256 KiB chunks, atomic temp sibling writes, byte verification,
 *   same-volume atomic rename, self-into-descendant guard, StatFs check, FAT32 4 GiB check,
 *   interactive Conflict dialog with Apply-to-all, partial temp cleanup on cancel/error).
 */
class ArchiveTransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeCancelHandle: Long = 0L

    private val cancelRequested = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelRequested.set(true)
                val h = activeCancelHandle
                if (h != 0L && CrimsonNative.isLoaded) {
                    CrimsonNative.nativeCancelSet(h, true)
                }
                TransferManager.updateJob(
                    TransferManager.jobState.value.copy(statusText = "Cancelling…"),
                )
            }
            ACTION_EXTRACT -> {
                cancelRequested.set(false)
                val archivePath = intent.getStringExtra(EXTRA_ARCHIVE) ?: return START_NOT_STICKY
                val destDir = intent.getStringExtra(EXTRA_DEST) ?: return START_NOT_STICKY
                val policy = ConflictPolicy.entries.getOrElse(intent.getIntExtra(EXTRA_POLICY, 0)) {
                    ConflictPolicy.OVERWRITE
                }
                startExtraction(archivePath, destDir, policy)
            }
            ACTION_CREATE_ARCHIVE -> {
                cancelRequested.set(false)
                val outPath = intent.getStringExtra(EXTRA_ARCHIVE) ?: return START_NOT_STICKY
                val fmtCode = intent.getIntExtra(EXTRA_FORMAT, OutputFormat.ZIP.code)
                val fmt = OutputFormat.entries.firstOrNull { it.code == fmtCode } ?: OutputFormat.ZIP
                val sources = intent.getStringArrayListExtra(EXTRA_SOURCES) ?: return START_NOT_STICKY
                startCreateArchive(outPath, fmt, sources)
            }
            ACTION_COPY, ACTION_MOVE -> {
                cancelRequested.set(false)
                val isMove = intent.action == ACTION_MOVE
                val sources = intent.getStringArrayListExtra(EXTRA_SOURCES) ?: return START_NOT_STICKY
                val destDir = intent.getStringExtra(EXTRA_DEST) ?: return START_NOT_STICKY
                startCopyOrMove(sources, destDir, isMove)
            }
            ACTION_TEST_ARCHIVE -> {
                cancelRequested.set(false)
                val archivePath = intent.getStringExtra(EXTRA_ARCHIVE) ?: return START_NOT_STICKY
                startTestArchive(archivePath)
            }
        }
        return START_NOT_STICKY
    }

    private fun startExtraction(archivePath: String, destDir: String, policy: ConflictPolicy) {
        val archiveName = File(archivePath).name
        startForeground(NOTIF_ID, buildNotification("Preparing $archiveName…", "", 0, indeterminate = true))
        TransferManager.updateJob(
            TransferJobState(active = true, title = "Extracting $archiveName", statusText = "Checking free space…"),
        )

        scope.launch {
            if (!CrimsonNative.isLoaded) {
                finishJob("Native CrimsonFS engine is unavailable on this build.", isError = true)
                return@launch
            }
            val archiveSize = runCatching { File(archivePath).length() }.getOrDefault(0L)
            val skipPreScan = FileOps.shouldSkipPreScan(archivePath, archiveSize)
            val totalExpected: Long = if (skipPreScan) {
                // Single streaming pass for large sequential compressed streams (.tar.gz/.tar.xz/etc.).
                val space = runCatching { StorageGuards.querySpace(destDir) }.getOrNull()
                if (space != null && space.availableBytes < LOW_SPACE_SAFETY_BYTES) {
                    finishJob("Not enough free space to start extraction (< 64 MB free).", isError = true)
                    return@launch
                }
                0L
            } else {
                val summary = CrimsonNative.inspectArchive(archivePath)
                val expected = summary?.totalUncompressedBytes ?: 0L
                val preflight = StorageGuards.checkBeforeExtract(
                    destDir = destDir,
                    requiredBytes = expected,
                    hasEntryOver4GiB = summary?.hasEntryOver4GiB ?: false,
                    likelyFat32 = false,
                )
                if (!preflight.ok) {
                    finishJob(preflight.message ?: "Insufficient storage space.", isError = true)
                    return@launch
                }
                expected
            }

            val cancelH = CrimsonNative.nativeCancelCreate()
            val progressH = CrimsonNative.nativeProgressCreate()
            activeCancelHandle = cancelH
            val startNs = System.nanoTime()
            val lowSpaceAborted = AtomicBoolean(false)

            val poller = launch {
                while (isActive) {
                    val freeNow = runCatching { StorageGuards.querySpace(destDir).availableBytes }.getOrDefault(Long.MAX_VALUE)
                    if (freeNow < LOW_SPACE_SAFETY_BYTES) {
                        lowSpaceAborted.set(true)
                        CrimsonNative.nativeCancelSet(cancelH, true)
                    }
                    val snap = CrimsonNative.readProgress(progressH)
                    if (snap != null && snap.totalBytes > 0L) {
                        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                        val elapsedSec = elapsed.toLong()
                        val speed = (snap.totalBytes / elapsed).toLong()
                        val pct = if (totalExpected > 0L) ((snap.totalBytes * 100) / totalExpected).toInt().coerceIn(0, 100) else 0
                        val status = if (totalExpected > 0L) "$pct%" else "Streaming…"
                        val notifDetail = if (totalExpected > 0L) {
                            "${snap.currentPath} · ${FileOps.formatBytes(speed)}/s"
                        } else {
                            "${FileOps.formatBytes(snap.totalBytes)} · ${FileOps.formatBytes(speed)}/s · ${FileOps.formatDuration(elapsedSec)}"
                        }
                        TransferManager.updateJob(
                            TransferJobState(
                                active = true,
                                title = "Extracting $archiveName",
                                currentFile = snap.currentPath,
                                bytesDone = snap.totalBytes,
                                bytesTotal = totalExpected,
                                speedBytesPerSec = speed,
                                elapsedSec = elapsedSec,
                                statusText = status,
                            ),
                        )
                        notifyProgress("Extracting $archiveName", notifDetail, pct, totalExpected == 0L)
                    }
                    delay(250L)
                }
            }

            val outStats = LongArray(3)
            val rc = CrimsonNative.nativeStreamExtract(
                archivePath.encodeToByteArray(),
                destDir.encodeToByteArray(),
                policy.code,
                cancelH,
                progressH,
                outStats,
            )
            poller.cancel()
            activeCancelHandle = 0L
            CrimsonNative.nativeCancelDestroy(cancelH)
            CrimsonNative.nativeProgressDestroy(progressH)
            TransferManager.bumpRefresh()

            when {
                lowSpaceAborted.get() -> finishJob("Stopped: low storage space (< 64 MB free). Partial file cleaned up.", isError = true)
                rc == 0 -> finishJob("Extracted ${outStats[0]} files", isError = false, totalDone = outStats[1])
                rc == -4 -> finishJob("Extraction cancelled", isError = false)
                rc == -3 -> finishJob("Blocked unsafe archive path (zip-slip protection)", isError = true)
                rc == -5 -> finishJob("Stopped due to file conflict", isError = true)
                else -> finishJob("Extraction failed (code $rc)", isError = true)
            }
        }
    }

    private fun startCreateArchive(outPath: String, format: OutputFormat, sourcePaths: List<String>) {
        val archiveName = File(outPath).name
        startForeground(NOTIF_ID, buildNotification("Creating $archiveName…", "", 0, indeterminate = true))
        TransferManager.updateJob(
            TransferJobState(active = true, title = "Creating $archiveName", statusText = "Scanning files…"),
        )

        scope.launch {
            if (!CrimsonNative.isLoaded) {
                finishJob("Native CrimsonFS engine is unavailable on this build.", isError = true)
                return@launch
            }
            val manifestLines = mutableListOf<String>()
            var totalExpected = 0L
            for (sp in sourcePaths) {
                val root = File(sp)
                if (!root.exists()) continue
                if (root.isFile) {
                    manifestLines += "${root.name}|${root.absolutePath}"
                    totalExpected += root.length()
                } else {
                    val baseParent = root.parentFile ?: root
                    root.walkTopDown().forEach { f ->
                        if (f.isFile) {
                            val rel = f.relativeTo(baseParent).path.replace('\\', '/')
                            manifestLines += "$rel|${f.absolutePath}"
                            totalExpected += f.length()
                        }
                    }
                }
            }
            if (manifestLines.isEmpty()) {
                finishJob("No files selected to compress.", isError = true)
                return@launch
            }

            val cancelH = CrimsonNative.nativeCancelCreate()
            val progressH = CrimsonNative.nativeProgressCreate()
            activeCancelHandle = cancelH
            val startNs = System.nanoTime()

            val poller = launch {
                while (isActive) {
                    val snap = CrimsonNative.readProgress(progressH)
                    if (snap != null && snap.totalBytes > 0L) {
                        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                        val speed = (snap.totalBytes / elapsed).toLong()
                        val pct = if (totalExpected > 0L) ((snap.totalBytes * 100) / totalExpected).toInt().coerceIn(0, 100) else 0
                        TransferManager.updateJob(
                            TransferJobState(
                                active = true,
                                title = "Creating $archiveName",
                                currentFile = snap.currentPath,
                                bytesDone = snap.totalBytes,
                                bytesTotal = totalExpected,
                                speedBytesPerSec = speed,
                                statusText = "$pct%",
                            ),
                        )
                        notifyProgress("Creating $archiveName", "${snap.currentPath} · ${FileOps.formatBytes(speed)}/s", pct, false)
                    }
                    delay(250L)
                }
            }

            val outBytes = LongArray(1)
            val tmpOut = File("$outPath.crimson.tmp")
            val rc = CrimsonNative.nativeStreamCreateArchive(
                tmpOut.absolutePath.encodeToByteArray(),
                format.code,
                manifestLines.joinToString("\n").encodeToByteArray(),
                cancelH,
                progressH,
                outBytes,
            )
            poller.cancel()
            activeCancelHandle = 0L
            CrimsonNative.nativeCancelDestroy(cancelH)
            CrimsonNative.nativeProgressDestroy(progressH)

            if (rc == 0 && tmpOut.exists()) {
                val finalFile = File(outPath)
                if (finalFile.exists()) finalFile.delete()
                tmpOut.renameTo(finalFile)
                TransferManager.bumpRefresh()
                finishJob("Created $archiveName", isError = false, totalDone = outBytes[0])
            } else {
                tmpOut.delete()
                TransferManager.bumpRefresh()
                finishJob(if (rc == -4) "Compression cancelled" else "Compression failed (code $rc)", isError = rc != -4)
            }
        }
    }

    private fun startCopyOrMove(sourcePaths: List<String>, destDirPath: String, isMove: Boolean) {
        val verb = if (isMove) "Moving" else "Copying"
        val title = "$verb ${sourcePaths.size} item${if (sourcePaths.size == 1) "" else "s"}"
        startForeground(NOTIF_ID, buildNotification(title, "Preparing…", 0, indeterminate = true))
        TransferManager.updateJob(TransferJobState(active = true, title = title, statusText = "Checking…"))

        scope.launch {
            val destDir = File(destDirPath)
            if (!destDir.exists() && !destDir.mkdirs()) {
                finishJob("Cannot create destination folder.", isError = true)
                return@launch
            }

            // Guard against copying/moving a folder into itself or a descendant.
            for (sp in sourcePaths) {
                val src = File(sp)
                if (src.isDirectory && FileOps.isSameOrDescendant(src.absolutePath, destDir.absolutePath)) {
                    finishJob("Cannot ${if (isMove) "move" else "copy"} '${src.name}' into itself or a subfolder.", isError = true)
                    return@launch
                }
            }

            var totalBytes = 0L
            for (sp in sourcePaths) {
                val f = File(sp)
                if (f.isFile) totalBytes += f.length()
                else if (f.isDirectory) f.walkTopDown().forEach { if (it.isFile) totalBytes += it.length() }
            }

            if (!isMove) {
                val preflight = StorageGuards.checkBeforeExtract(destDirPath, totalBytes, false)
                if (!preflight.ok) {
                    finishJob(preflight.message ?: "Not enough free space.", isError = true)
                    return@launch
                }
            }

            var stickyPolicy: ConflictPolicy? = AppSettingsStore.flow(this@ArchiveTransferService)
                .first()
                .defaultConflictPolicy
                .toTransferPolicyOrNull()
            var bytesDone = 0L
            var completed = 0
            val startNs = System.nanoTime()
            val buf = ByteArray(STREAM_CHUNK_BYTES)
            var lastUiMs = 0L

            fun reportProgress(fileName: String, force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastUiMs < 180L) return
                lastUiMs = now
                val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                val speed = (bytesDone / elapsed).toLong()
                val pct = if (totalBytes > 0L) ((bytesDone * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
                TransferManager.updateJob(
                    TransferJobState(
                        active = true,
                        title = title,
                        currentFile = fileName,
                        bytesDone = bytesDone,
                        bytesTotal = totalBytes,
                        speedBytesPerSec = speed,
                        statusText = "$pct%",
                    ),
                )
                notifyProgress(title, "$fileName · ${FileOps.formatBytes(speed)}/s", pct, totalBytes == 0L)
            }

            suspend fun resolveTarget(srcName: String, candidate: File): File? {
                if (!candidate.exists()) return candidate
                val policy = stickyPolicy ?: run {
                    val decision = TransferManager.awaitConflictDecision(srcName, candidate.absolutePath)
                    if (decision.applyToAll) stickyPolicy = decision.policy
                    decision.policy
                }
                return when (policy) {
                    ConflictPolicy.OVERWRITE -> candidate
                    ConflictPolicy.SKIP -> null
                    ConflictPolicy.RENAME -> FileOps.uniqueSiblingFile(candidate.parentFile ?: destDir, candidate.name)
                    ConflictPolicy.ABORT -> {
                        cancelRequested.set(true)
                        null
                    }
                }
            }

            suspend fun copyOneFile(src: File, dstDir: File, targetName: String): Boolean {
                val target = resolveTarget(src.name, File(dstDir, targetName)) ?: return false
                if (src.absolutePath == target.absolutePath) return true

                // Same-volume atomic Move fast path.
                if (isMove && !target.exists() && src.renameTo(target)) {
                    bytesDone += target.length()
                    reportProgress(target.name, force = true)
                    return true
                }

                // Cross-volume/fallback streaming copy into sibling temp file + byte verify + atomic commit.
                val tmp = File(target.parentFile, "${target.name}.crimson.tmp")
                var written = 0L
                val expected = src.length()
                try {
                    FileInputStream(src).use { inp ->
                        FileOutputStream(tmp).use { out ->
                            while (true) {
                                if (cancelRequested.get()) {
                                    tmp.delete()
                                    return false
                                }
                                val n = inp.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                written += n
                                bytesDone += n
                                reportProgress(src.name)
                            }
                            out.fd.sync()
                        }
                    }
                    if (written != expected) {
                        tmp.delete()
                        throw IllegalStateException("Byte count mismatch for ${src.name} ($written != $expected)")
                    }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.delete()
                        throw IllegalStateException("Could not commit ${target.name}")
                    }
                    if (isMove) src.delete()
                    return true
                } catch (e: Exception) {
                    tmp.delete()
                    throw e
                }
            }

            try {
                for (sp in sourcePaths) {
                    if (cancelRequested.get()) break
                    val src = File(sp)
                    if (!src.exists()) continue
                    if (src.isFile) {
                        if (copyOneFile(src, destDir, src.name)) completed++
                    } else if (src.isDirectory) {
                        val destRoot = File(destDir, src.name)
                        // Fast same-volume atomic directory rename when destination doesn't exist.
                        if (isMove && !destRoot.exists() && src.renameTo(destRoot)) {
                            completed++
                            continue
                        }
                        var okAll = true
                        for (entry in src.walkTopDown()) {
                            if (cancelRequested.get()) break
                            val rel = entry.relativeTo(src).path
                            val targetFolder = if (rel.isEmpty()) destRoot else File(destRoot, rel).parentFile ?: destRoot
                            if (entry.isDirectory) {
                                val d = if (rel.isEmpty()) destRoot else File(destRoot, rel)
                                d.mkdirs()
                            } else {
                                targetFolder.mkdirs()
                                if (!copyOneFile(entry, targetFolder, entry.name)) okAll = false
                            }
                        }
                        if (okAll && !cancelRequested.get()) {
                            if (isMove) src.deleteRecursively()
                            completed++
                        }
                    }
                }
                if (isMove && !cancelRequested.get()) FileClipboard.clear()
                TransferManager.bumpRefresh()
                if (cancelRequested.get()) {
                    finishJob("Transfer cancelled", isError = false, totalDone = bytesDone)
                } else {
                    val past = if (isMove) "Moved" else "Copied"
                    finishJob("$past $completed item${if (completed == 1) "" else "s"}", isError = false, totalDone = bytesDone)
                }
            } catch (e: Exception) {
                TransferManager.bumpRefresh()
                finishJob(e.message ?: "Transfer failed", isError = true, totalDone = bytesDone)
            }
        }
    }

    private fun startTestArchive(archivePath: String) {
        val archiveName = File(archivePath).name
        startForeground(NOTIF_ID, buildNotification("Testing $archiveName…", "Checking integrity & safety…", 0, indeterminate = true))
        TransferManager.updateJob(
            TransferJobState(active = true, title = "Testing $archiveName", statusText = "Testing…"),
        )
        scope.launch {
            if (!CrimsonNative.isLoaded) {
                finishJob("Native CrimsonFS engine is unavailable on this build.", isError = true)
                return@launch
            }
            val cancelH = CrimsonNative.nativeCancelCreate()
            activeCancelHandle = cancelH
            val outBytes = LongArray(1)
            val rc = CrimsonNative.nativeStreamTestArchive(archivePath.encodeToByteArray(), cancelH, outBytes)
            activeCancelHandle = 0L
            CrimsonNative.nativeCancelDestroy(cancelH)
            when (rc) {
                0 -> finishJob("OK · ${FileOps.formatBytes(outBytes[0])} verified", isError = false, totalDone = outBytes[0])
                -4 -> finishJob("Test cancelled", isError = false)
                -3 -> finishJob("Unsafe entry path detected (zip-slip blocked)", isError = true)
                else -> finishJob("Archive test failed (code $rc)", isError = true)
            }
        }
    }

    private fun finishJob(message: String, isError: Boolean, totalDone: Long = TransferManager.jobState.value.bytesDone) {
        DirectoryLoader.invalidate()
        TransferManager.bumpRefresh()
        TransferManager.updateJob(
            TransferManager.jobState.value.copy(
                active = false,
                bytesDone = totalDone,
                statusText = message,
                isError = isError,
            ),
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifyProgress(title: String, text: String, progress: Int, indeterminate: Boolean) {
        getSystemService(NotificationManager::class.java).notify(
            NOTIF_ID,
            buildNotification(title, text, progress, indeterminate),
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_transfers),
                NotificationManager.IMPORTANCE_LOW,
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(title: String, text: String, progress: Int, indeterminate: Boolean): Notification {
        val cancelIntent = Intent(this, ArchiveTransferService::class.java).apply { action = ACTION_CANCEL }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val cancelPi = PendingIntent.getService(this, 1, cancelIntent, flags)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(0, getString(R.string.notif_action_cancel), cancelPi)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STREAM_CHUNK_BYTES = 256 * 1024
        private const val LOW_SPACE_SAFETY_BYTES = 64L * 1024L * 1024L // 64 MiB
        private const val CHANNEL_ID = "crimson_transfers"
        private const val NOTIF_ID = 1001
        private const val ACTION_EXTRACT = "dev.crimsonfs.action.EXTRACT"
        private const val ACTION_CREATE_ARCHIVE = "dev.crimsonfs.action.CREATE_ARCHIVE"
        private const val ACTION_COPY = "dev.crimsonfs.action.COPY"
        private const val ACTION_MOVE = "dev.crimsonfs.action.MOVE"
        private const val ACTION_TEST_ARCHIVE = "dev.crimsonfs.action.TEST_ARCHIVE"
        private const val ACTION_CANCEL = "dev.crimsonfs.action.CANCEL"
        private const val EXTRA_ARCHIVE = "archive"
        private const val EXTRA_DEST = "dest"
        private const val EXTRA_POLICY = "policy"
        private const val EXTRA_FORMAT = "format"
        private const val EXTRA_SOURCES = "sources"

        val jobState: StateFlow<TransferJobState> get() = TransferManager.jobState

        private fun startServiceCompat(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun enqueueExtract(context: Context, archivePath: String, destDir: String, policy: ConflictPolicy) {
            startServiceCompat(
                context,
                Intent(context, ArchiveTransferService::class.java).apply {
                    action = ACTION_EXTRACT
                    putExtra(EXTRA_ARCHIVE, archivePath)
                    putExtra(EXTRA_DEST, destDir)
                    putExtra(EXTRA_POLICY, policy.code)
                },
            )
        }

        fun enqueueCreateArchive(context: Context, outPath: String, format: OutputFormat, sources: List<File>) {
            startServiceCompat(
                context,
                Intent(context, ArchiveTransferService::class.java).apply {
                    action = ACTION_CREATE_ARCHIVE
                    putExtra(EXTRA_ARCHIVE, outPath)
                    putExtra(EXTRA_FORMAT, format.code)
                    putStringArrayListExtra(EXTRA_SOURCES, ArrayList(sources.map { it.absolutePath }))
                },
            )
        }

        fun enqueueCopy(context: Context, sourcePaths: ArrayList<String>, destDir: String) {
            startServiceCompat(
                context,
                Intent(context, ArchiveTransferService::class.java).apply {
                    action = ACTION_COPY
                    putStringArrayListExtra(EXTRA_SOURCES, sourcePaths)
                    putExtra(EXTRA_DEST, destDir)
                },
            )
        }

        fun enqueueMove(context: Context, sourcePaths: ArrayList<String>, destDir: String) {
            startServiceCompat(
                context,
                Intent(context, ArchiveTransferService::class.java).apply {
                    action = ACTION_MOVE
                    putStringArrayListExtra(EXTRA_SOURCES, sourcePaths)
                    putExtra(EXTRA_DEST, destDir)
                },
            )
        }

        fun enqueueTestArchive(context: Context, archivePath: String) {
            startServiceCompat(
                context,
                Intent(context, ArchiveTransferService::class.java).apply {
                    action = ACTION_TEST_ARCHIVE
                    putExtra(EXTRA_ARCHIVE, archivePath)
                },
            )
        }

        fun requestCancel(context: Context) {
            context.startService(Intent(context, ArchiveTransferService::class.java).apply { action = ACTION_CANCEL })
        }
    }
}
