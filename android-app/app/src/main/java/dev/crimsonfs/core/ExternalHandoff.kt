package dev.crimsonfs.core

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Clean "Open With..." handoff for game/mod/emulator files (`.obb`, `.sav`, `.iso`, `.lua`,
 * `.json`, `.cfg`, `.ini`, etc.) preserving exact filenames via `FileProvider`.
 */
object ExternalHandoff {
    fun openWith(context: Context, file: File, forcedMime: String? = null): Result<Unit> = runCatching {
        val ext = file.extension.lowercase()
        val mime = forcedMime
            ?: when (ext) {
                "obb", "sav", "iso", "cfg", "ini", "lua" -> "application/octet-stream"
                "json" -> "application/json"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            }

        val authority = "${context.packageName}.fileprovider"
        val serve = try {
            FileProvider.getUriForFile(context, authority, file)
            file
        } catch (_: IllegalArgumentException) {
            val dir = File(context.cacheDir, "handoff").apply { mkdirs() }
            File(dir, file.name).also { dst ->
                file.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out, 256 * 1024) } }
            }
        }

        val uri = FileProvider.getUriForFile(context, authority, serve)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(view, "Open ${file.name} with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
