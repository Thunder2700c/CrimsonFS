package dev.crimsonfs.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage Access Framework backend using user-granted `ACTION_OPEN_DOCUMENT_TREE`
 * URIs with persisted permissions across app restarts.
 */
class SafStorageProvider(private val context: Context) : StorageProvider {
    override val backendName: String = "SAF"

    override fun isAvailable(): Boolean = persistedTreeUris().isNotEmpty()

    fun persistedTreeUris(): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri }

    fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
    }

    fun revokeTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.releasePersistableUriPermission(treeUri, flags) }
    }

    private fun resolveDoc(uriString: String): DocumentFile? {
        val uri = Uri.parse(uriString)
        return DocumentFile.fromTreeUri(context, uri)
            ?: DocumentFile.fromSingleUri(context, uri)
    }

    override fun list(path: String): StorageResult<List<StorageItem>> {
        val root = resolveDoc(path)
            ?: return StorageResult.UnsupportedAccess(
                path,
                "No persisted SAF permission for this folder. Tap 'Grant folder access' to choose it.",
            )
        if (!root.canRead()) {
            return StorageResult.PermissionDenied(path, "SAF read permission revoked or unavailable.")
        }
        val items = root.listFiles().map { df ->
            StorageItem(
                name = df.name ?: "(unnamed)",
                path = df.uri.toString(),
                isDirectory = df.isDirectory,
                sizeBytes = if (df.isFile) df.length() else 0L,
                lastModifiedMs = df.lastModified(),
                canWrite = df.canWrite(),
            )
        }.sortedWith(compareByDescending<StorageItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        return StorageResult.Ok(items)
    }

    override fun exists(path: String): Boolean = resolveDoc(path)?.exists() == true

    override fun mkdirs(path: String): StorageResult<Unit> =
        StorageResult.UnsupportedAccess(path, "Use createSubdir(parentTreeUri, name) for SAF trees.")

    fun createSubdir(parentUri: String, name: String): StorageResult<DocumentFile> {
        val parent = resolveDoc(parentUri)
            ?: return StorageResult.PermissionDenied(parentUri, "SAF parent unavailable")
        val created = parent.createDirectory(name)
            ?: return StorageResult.Failed("SAF could not create folder '$name'")
        return StorageResult.Ok(created)
    }

    override fun delete(path: String): StorageResult<Unit> {
        val doc = resolveDoc(path) ?: return StorageResult.Failed("Document not found")
        return if (doc.delete()) StorageResult.Ok(Unit)
        else StorageResult.PermissionDenied(path, "SAF delete denied")
    }

    override fun rename(fromPath: String, toName: String): StorageResult<Unit> {
        val doc = resolveDoc(fromPath) ?: return StorageResult.Failed("Document not found")
        return if (doc.renameTo(toName)) StorageResult.Ok(Unit)
        else StorageResult.Failed("SAF rename failed")
    }

    override fun openRead(path: String): StorageResult<InputStream> = try {
        val stream = context.contentResolver.openInputStream(Uri.parse(path))
            ?: return StorageResult.Failed("SAF openInputStream returned null")
        StorageResult.Ok(stream)
    } catch (e: SecurityException) {
        StorageResult.PermissionDenied(path, e.message ?: "SAF read denied")
    } catch (e: Exception) {
        StorageResult.Failed(e.message ?: "SAF read failed", e)
    }

    override fun openWrite(path: String): StorageResult<OutputStream> = try {
        val stream = context.contentResolver.openOutputStream(Uri.parse(path), "wt")
            ?: return StorageResult.Failed("SAF openOutputStream returned null")
        StorageResult.Ok(stream)
    } catch (e: SecurityException) {
        StorageResult.PermissionDenied(path, e.message ?: "SAF write denied")
    } catch (e: Exception) {
        StorageResult.Failed(e.message ?: "SAF write failed", e)
    }
}
