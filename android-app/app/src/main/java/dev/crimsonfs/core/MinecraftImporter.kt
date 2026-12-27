package dev.crimsonfs.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

sealed class MinecraftImportResult {
    data object Launched : MinecraftImportResult()
    data class Error(val message: String) : MinecraftImportResult()
}

/**
 * Direct Minecraft Bedrock importer strictly gated to explicit `.mcpack`, `.mcaddon`,
 * `.mcworld`, and `.mctemplate` files (NEVER `.zip`, NEVER `addon.mcpack.zip`).
 *
 * Uses `FileProvider` with exact preserved filename, MIME `application/octet-stream`,
 * explicit `grantUriPermission`, and targets `com.mojang.minecraftpe`.
 */
object MinecraftImporter {
    const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"

    fun isMinecraftInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(MINECRAFT_PACKAGE, PackageManager.GET_ACTIVITIES)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun importToMinecraft(context: Context, sourceFile: File): MinecraftImportResult {
        val kind = CrimsonNative.classify(sourceFile.name)
        if (!kind.isMinecraftDirect) {
            return MinecraftImportResult.Error(
                "Only .mcpack, .mcaddon, .mcworld, and .mctemplate files import directly to Minecraft. ZIP files always stay archives.",
            )
        }
        if (!isMinecraftInstalled(context)) {
            return MinecraftImportResult.Error(
                "Minecraft Bedrock ($MINECRAFT_PACKAGE) is not installed on this device.",
            )
        }
        if (!sourceFile.exists() || !sourceFile.canRead()) {
            return MinecraftImportResult.Error("Cannot read ${sourceFile.name}")
        }

        val authority = "${context.packageName}.fileprovider"
        val serveFile = stageIfNeeded(context, sourceFile) ?: return MinecraftImportResult.Error(
            "Could not prepare ${sourceFile.name} for sharing.",
        )

        val uri: Uri = try {
            FileProvider.getUriForFile(context, authority, serveFile)
        } catch (e: IllegalArgumentException) {
            return MinecraftImportResult.Error("FileProvider rejected path: ${e.message}")
        }

        return try {
            context.grantUriPermission(
                MINECRAFT_PACKAGE,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/octet-stream")
                setPackage(MINECRAFT_PACKAGE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            MinecraftImportResult.Launched
        } catch (e: Exception) {
            MinecraftImportResult.Error("Could not launch Minecraft: ${e.message}")
        }
    }

    /**
     * Only stage into `cacheDir/minecraft_imports/` preserving exact filename when the source
     * cannot be served directly by FileProvider (e.g., outside external_storage root).
     */
    private fun stageIfNeeded(context: Context, sourceFile: File): File? {
        val authority = "${context.packageName}.fileprovider"
        return try {
            FileProvider.getUriForFile(context, authority, sourceFile)
            sourceFile
        } catch (_: IllegalArgumentException) {
            val stageDir = File(context.cacheDir, "minecraft_imports").apply { mkdirs() }
            val staged = File(stageDir, sourceFile.name)
            sourceFile.inputStream().use { input ->
                staged.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                }
            }
            staged
        }
    }
}
