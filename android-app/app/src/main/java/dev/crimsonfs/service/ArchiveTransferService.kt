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
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.storage.StorageGuards
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class TransferJobState(
    val active: Boolean = false,
    val title: String = "",
    val currentFile: String = "",
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val statusText: String = "Idle",
    val isError: Boolean = false,
)

/**
 * Dedicated `FOREGROUND_SERVICE_DATA_SYNC` service for 2 GB to 100 GB+ streaming archive jobs.
 * Keeps transfers alive when the screen turns off and wires a real Cancel button directly into
 * Blood's cross-thread atomic cancel handle checked on every 256 KiB chunk.
 */
class ArchiveTransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeCancelHandle: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val h = activeCancelHandle
                if (h != 0L && CrimsonNative.isLoaded) {
                    CrimsonNative.nativeCancelSet(h, true)
                }
                _jobState.value = _jobState.value.copy(statusText = "Cancelling…")
            }
            ACTION_EXTRACT -> {
                val archivePath = intent.getStringExtra(EXTRA_ARCHIVE) ?: return START_NOT_STICKY
                val destDir = intent.getStringExtra(EXTRA_DEST) ?: return START_NOT_STICKY
                val policy = ConflictPolicy.entries.getOrElse(intent.getIntExtra(EXTRA_POLICY, 0)) {
                    ConflictPolicy.OVERWRITE
                }
                startExtraction(archivePath, destDir, policy)
            }
        }
        return START_NOT_STICKY
    }

    private fun startExtraction(archivePath: String, destDir: String, policy: ConflictPolicy) {
        val archiveName = File(archivePath).name
        startForeground(NOTIF_ID, buildNotification("Preparing $archiveName…", "", 0, indeterminate = true))
        _jobState.value = TransferJobState(
            active = true,
            title = "Extracting $archiveName",
            statusText = "Checking free space…",
        )

        scope.launch {
            if (!CrimsonNative.isLoaded) {
                finishJob("Native CrimsonFS engine is unavailable on this build.", isError = true)
                return@launch
            }
            val summary = CrimsonNative.inspectArchive(archivePath)
            val totalExpected = summary?.totalUncompressedBytes ?: 0L
            val preflight = StorageGuards.checkBeforeExtract(
                destDir = destDir,
                requiredBytes = totalExpected,
                hasEntryOver4GiB = summary?.hasEntryOver4GiB ?: false,
                likelyFat32 = false,
            )
            if (!preflight.ok) {
                finishJob(preflight.message ?: "Insufficient storage space.", isError = true)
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
                        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                        val speed = (snap.totalBytes / elapsedSec).toLong()
                        val pct = if (totalExpected > 0L) ((snap.totalBytes * 100) / totalExpected).toInt().coerceIn(0, 100) else 0
                        _jobState.value = TransferJobState(
                            active = true,
                            title = "Extracting $archiveName",
                            currentFile = snap.currentPath,
                            bytesDone = snap.totalBytes,
                            bytesTotal = totalExpected,
                            speedBytesPerSec = speed,
                            statusText = if (totalExpected > 0L) "$pct%" else "Working…",
                        )
                        val nm = getSystemService(NotificationManager::class.java)
                        val speedMb = "%.1f MB/s".format(speed / 1_048_576.0)
                        nm.notify(
                            NOTIF_ID,
                            buildNotification("Extracting $archiveName", "${snap.currentPath} · $speedMb", pct, totalExpected == 0L),
                        )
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

            when (rc) {
                0 -> finishJob("Extracted ${outStats[0]} files", isError = false, totalDone = outStats[1])
                -4 -> finishJob("Extraction cancelled", isError = false)
                -3 -> finishJob("Blocked unsafe archive path (zip-slip protection)", isError = true)
                -5 -> finishJob("Stopped due to file conflict", isError = true)
                else -> finishJob("Extraction failed (code $rc)", isError = true)
            }
        }
    }

    private fun finishJob(message: String, isError: Boolean, totalDone: Long = _jobState.value.bytesDone) {
        _jobState.value = _jobState.value.copy(
            active = false,
            bytesDone = totalDone,
            statusText = message,
            isError = isError,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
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
        private const val CHANNEL_ID = "crimson_transfers"
        private const val NOTIF_ID = 1001
        private const val ACTION_EXTRACT = "dev.crimsonfs.action.EXTRACT"
        private const val ACTION_CANCEL = "dev.crimsonfs.action.CANCEL"
        private const val EXTRA_ARCHIVE = "archive"
        private const val EXTRA_DEST = "dest"
        private const val EXTRA_POLICY = "policy"

        private val _jobState = MutableStateFlow(TransferJobState())
        val jobState: StateFlow<TransferJobState> = _jobState

        fun enqueueExtract(context: Context, archivePath: String, destDir: String, policy: ConflictPolicy) {
            val intent = Intent(context, ArchiveTransferService::class.java).apply {
                action = ACTION_EXTRACT
                putExtra(EXTRA_ARCHIVE, archivePath)
                putExtra(EXTRA_DEST, destDir)
                putExtra(EXTRA_POLICY, policy.code)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun requestCancel(context: Context) {
            val intent = Intent(context, ArchiveTransferService::class.java).apply { action = ACTION_CANCEL }
            context.startService(intent)
        }
    }
}
