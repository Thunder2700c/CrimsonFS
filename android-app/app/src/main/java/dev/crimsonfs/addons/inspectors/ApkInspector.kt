package dev.crimsonfs.addons.inspectors

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkReport(
    val fileName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val nativeAbis: List<String>,
    val permissions: List<String>,
    val certSha256: String,
    val isBundle: Boolean,
    val bundleNote: String? = null,
)

object ApkInspector {
    @Suppress("DEPRECATION")
    fun inspect(context: Context, file: File): Result<ApkReport> = runCatching {
        val lower = file.name.lowercase()
        if (lower.endsWith(".xapk") || lower.endsWith(".apkm") || lower.endsWith(".apks")) {
            val zf = ZipFile(file)
            zf.use { z ->
                val entries = z.entries().toList()
                val apkNames = entries.map { it.name }.filter { it.lowercase().endsWith(".apk") }
                val baseEntry = entries.firstOrNull { it.name.lowercase().endsWith("base.apk") }
                    ?: entries.firstOrNull { it.name.lowercase().endsWith(".apk") }
                    ?: error("No APK entry found inside bundle '${file.name}'.")
                val staged = File(context.cacheDir, "apk_inspect_${System.nanoTime()}.apk")
                try {
                    z.getInputStream(baseEntry).use { inp -> staged.outputStream().use { out -> inp.copyTo(out) } }
                    val inner = inspectSingleApk(context, staged, file.name)
                    inner.copy(
                        isBundle = true,
                        bundleNote = "Contains ${apkNames.size} APK(s): ${apkNames.joinToString(", ")}",
                    )
                } finally {
                    staged.delete()
                }
            }
        } else {
            inspectSingleApk(context, file, file.name)
        }
    }

    @Suppress("DEPRECATION")
    private fun inspectSingleApk(context: Context, apkFile: File, displayName: String): ApkReport {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: error("Could not parse APK metadata from '$displayName'.")

        val appInfo = info.applicationInfo
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) (appInfo?.minSdkVersion ?: 0) else 0
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val perms = info.requestedPermissions?.toList()?.sorted() ?: emptyList()

        val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val s = info.signingInfo
            if (s != null) {
                if (s.hasMultipleSigners()) s.apkContentsSigners.firstOrNull()?.toByteArray()
                else s.signingCertificateHistory.firstOrNull()?.toByteArray()
            } else {
                null
            }
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        }
        val certSha = sigBytes?.let { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }
        } ?: "Unavailable"

        val abis = runCatching {
            ZipFile(apkFile).use { z ->
                z.entries().toList()
                    .mapNotNull { e ->
                        val p = e.name
                        if (p.startsWith("lib/") && p.endsWith(".so")) p.split('/').getOrNull(1) else null
                    }
                    .distinct()
                    .sorted()
            }
        }.getOrDefault(emptyList())

        return ApkReport(
            fileName = displayName,
            packageName = info.packageName ?: "unknown",
            versionName = info.versionName ?: "?",
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            nativeAbis = abis,
            permissions = perms,
            certSha256 = certSha,
            isBundle = false,
        )
    }
}
