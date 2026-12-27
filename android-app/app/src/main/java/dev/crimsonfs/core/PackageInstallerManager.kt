package dev.crimsonfs.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.MessageDigest

sealed class InstallState {
    data object Idle : InstallState()
    data class Validating(val count: Int) : InstallState()
    data class Installing(val packageName: String) : InstallState()
    data class PendingConfirmation(val packageName: String) : InstallState()
    data class Success(val packageName: String) : InstallState()
    data class Failed(val reason: String) : InstallState()
}

data class ValidatedApkSet(
    val packageName: String,
    val versionCode: Long,
    val apks: List<File>,
    val obbFiles: List<File> = emptyList(),
)

/**
 * Validated APK / Split APK / XAPK installer using Android `PackageInstaller`.
 * Strictly checks matching package name, version code, signing certificates, unique split
 * names, and base APK presence BEFORE opening or committing any session.
 */
object PackageInstallerManager {
    const val ACTION_INSTALL_RESULT = "dev.crimsonfs.action.INSTALL_RESULT"
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state

    fun updateState(newState: InstallState) {
        _state.value = newState
    }

    @Suppress("DEPRECATION")
    private fun readApkInfo(pm: PackageManager, apk: File): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return pm.getPackageArchiveInfo(apk.absolutePath, flags)
    }

    @Suppress("DEPRECATION")
    private fun certFingerprint(info: PackageInfo): String? {
        val sigBytes: ByteArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun validateApkSet(
        context: Context,
        apks: List<File>,
        obbFiles: List<File> = emptyList(),
        isUpdate: Boolean = false,
    ): Result<ValidatedApkSet> {
        if (apks.isEmpty()) return Result.failure(IllegalArgumentException("No APK files found."))
        val pm = context.packageManager
        val infos = apks.map { file ->
            readApkInfo(pm, file) ?: return Result.failure(
                IllegalArgumentException("Invalid or unreadable APK: ${file.name}"),
            )
        }

        val expectedPkg = infos.first().packageName
        val expectedVer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            infos.first().longVersionCode
        } else {
            @Suppress("DEPRECATION")
            infos.first().versionCode.toLong()
        }
        val expectedCert = certFingerprint(infos.first())
        val seenSplits = mutableSetOf<String>()
        var hasBase = false

        for ((idx, info) in infos.withIndex()) {
            val file = apks[idx]
            if (info.packageName != expectedPkg) {
                return Result.failure(
                    IllegalArgumentException("Package mismatch in ${file.name}: expected $expectedPkg, got ${info.packageName}"),
                )
            }
            val ver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            if (ver != expectedVer) {
                return Result.failure(
                    IllegalArgumentException("Version mismatch in ${file.name}: expected $expectedVer, got $ver"),
                )
            }
            val cert = certFingerprint(info)
            if (expectedCert != null && cert != expectedCert) {
                return Result.failure(
                    IllegalArgumentException("Signing certificate mismatch in ${file.name}"),
                )
            }
            val splitName = info.splitNames?.firstOrNull() ?: "base"
            if (!seenSplits.add(splitName)) {
                return Result.failure(
                    IllegalArgumentException("Duplicate split name '$splitName' in ${file.name}"),
                )
            }
            if (splitName == "base" || file.name.equals("base.apk", ignoreCase = true) || apks.size == 1) {
                hasBase = true
            }
        }

        if (!hasBase && !isUpdate) {
            return Result.failure(
                IllegalArgumentException("Missing base APK required for a new installation of $expectedPkg."),
            )
        }

        return Result.success(ValidatedApkSet(expectedPkg, expectedVer, apks, obbFiles))
    }

    fun installValidated(context: Context, set: ValidatedApkSet) {
        _state.value = InstallState.Installing(set.packageName)
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(set.packageName)
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            for (apk in set.apks) {
                session.openWrite(apk.name, 0, apk.length()).use { out ->
                    apk.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 256 * 1024)
                    }
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java).apply {
                action = ACTION_INSTALL_RESULT
                putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, set.packageName)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        } catch (e: Exception) {
            session.abandon()
            _state.value = InstallState.Failed(e.message ?: "Install session failed")
        }
    }
}

/**
 * Only marks install as Success when Android explicitly delivers `PackageInstaller.STATUS_SUCCESS`.
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME) ?: "app"
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                PackageInstallerManager.updateState(InstallState.PendingConfirmation(pkg))
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                PackageInstallerManager.updateState(InstallState.Success(pkg))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                PackageInstallerManager.updateState(InstallState.Failed("Installation cancelled."))
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Installation failed ($status)"
                PackageInstallerManager.updateState(InstallState.Failed(msg))
            }
        }
    }
}
