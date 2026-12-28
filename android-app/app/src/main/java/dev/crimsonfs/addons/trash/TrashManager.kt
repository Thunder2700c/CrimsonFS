package dev.crimsonfs.addons.trash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.ui.theme.themeDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val storedPath: String,
    val deletedAtMs: Long,
    val sizeBytes: Long,
    val isDir: Boolean,
)

/**
 * Optional Recycle Bin (`.crimsonfs_trash`) — OFF by default until enabled by the user.
 */
object TrashManager {
    private val KEY_ENABLED = booleanPreferencesKey("trash_enabled")
    const val TRASH_DIR_NAME = ".crimsonfs_trash"

    fun enabledFlow(context: Context): Flow<Boolean> = context.themeDataStore.data.map { p ->
        p[KEY_ENABLED] ?: false
    }

    suspend fun setEnabled(context: Context, enabled: Boolean) {
        context.themeDataStore.edit { it[KEY_ENABLED] = enabled }
    }

    private fun trashRoot(internalRoot: String): File = File(internalRoot, TRASH_DIR_NAME).apply { mkdirs() }
    private fun metaDir(internalRoot: String): File = File(trashRoot(internalRoot), ".meta").apply { mkdirs() }

    fun moveToTrash(internalRoot: String, target: File): Result<TrashItem> = runCatching {
        val id = UUID.randomUUID().toString()
        val stored = File(trashRoot(internalRoot), "${id}_${target.name}")
        val size = if (target.isDirectory) target.walkTopDown().filter { it.isFile }.sumOf { it.length() } else target.length()
        val isDir = target.isDirectory
        val moved = target.renameTo(stored)
        if (!moved) {
            if (isDir) {
                target.copyRecursively(stored, overwrite = true)
                target.deleteRecursively()
            } else {
                target.copyTo(stored, overwrite = true)
                target.delete()
            }
        }
        val item = TrashItem(id, target.name, target.absolutePath, stored.absolutePath, System.currentTimeMillis(), size, isDir)
        val json = JSONObject().apply {
            put("id", item.id)
            put("name", item.name)
            put("originalPath", item.originalPath)
            put("storedPath", item.storedPath)
            put("deletedAtMs", item.deletedAtMs)
            put("sizeBytes", item.sizeBytes)
            put("isDir", item.isDir)
        }
        File(metaDir(internalRoot), "$id.json").writeText(json.toString())
        item
    }

    fun list(internalRoot: String): List<TrashItem> {
        val dir = metaDir(internalRoot)
        return dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { mf ->
            runCatching {
                val o = JSONObject(mf.readText())
                TrashItem(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    originalPath = o.getString("originalPath"),
                    storedPath = o.getString("storedPath"),
                    deletedAtMs = o.getLong("deletedAtMs"),
                    sizeBytes = o.getLong("sizeBytes"),
                    isDir = o.getBoolean("isDir"),
                )
            }.getOrNull()
        }.sortedByDescending { it.deletedAtMs }
    }

    fun restore(internalRoot: String, item: TrashItem): Result<String> = runCatching {
        val src = File(item.storedPath)
        require(src.exists()) { "Trashed item no longer exists on disk." }
        val orig = File(item.originalPath)
        orig.parentFile?.mkdirs()
        val dest = if (orig.exists()) FileOps.uniqueSiblingFile(orig.parentFile!!, orig.name) else orig
        if (!src.renameTo(dest)) {
            if (item.isDir) { src.copyRecursively(dest, true); src.deleteRecursively() }
            else { src.copyTo(dest, true); src.delete() }
        }
        File(metaDir(internalRoot), "${item.id}.json").delete()
        dest.name
    }

    fun deleteForever(internalRoot: String, item: TrashItem) {
        val f = File(item.storedPath)
        if (f.isDirectory) f.deleteRecursively() else f.delete()
        File(metaDir(internalRoot), "${item.id}.json").delete()
    }

    fun emptyTrash(internalRoot: String) {
        val root = File(internalRoot, TRASH_DIR_NAME)
        if (root.exists()) root.deleteRecursively()
    }
}
