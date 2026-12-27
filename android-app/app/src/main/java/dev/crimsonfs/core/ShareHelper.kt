package dev.crimsonfs.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Share single or multiple files strictly via `FileProvider` `content://` URIs
 * (never raw `file://` URIs).
 */
object ShareHelper {
    private fun serveUri(context: Context, file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        val serveFile = try {
            FileProvider.getUriForFile(context, authority, file)
            file
        } catch (_: IllegalArgumentException) {
            val dir = File(context.cacheDir, "handoff").apply { mkdirs() }
            File(dir, file.name).also { dst ->
                file.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out, 256 * 1024) } }
            }
        }
        return FileProvider.getUriForFile(context, authority, serveFile)
    }

    private fun guessMime(file: File): String {
        val ext = file.extension.lowercase()
        return when (ext) {
            "zip", "tar", "gz", "zst", "xz", "lz4", "7z", "iso",
            "mcpack", "mcaddon", "mcworld", "mctemplate", "obb",
            -> "application/octet-stream"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun shareFiles(context: Context, files: List<File>): Result<Unit> = runCatching {
        val regular = files.filter { it.isFile }
        require(regular.isNotEmpty()) { "Only files can be shared directly." }

        val intent = if (regular.size == 1) {
            val uri = serveUri(context, regular.first())
            Intent(Intent.ACTION_SEND).apply {
                type = guessMime(regular.first())
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(regular.map { serveUri(context, it) })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(intent, "Share ${regular.size} file${if (regular.size == 1) "" else "s"}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
