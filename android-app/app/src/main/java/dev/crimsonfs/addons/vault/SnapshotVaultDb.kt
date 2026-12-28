package dev.crimsonfs.addons.vault

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class PinnedFolder(
    val id: Long,
    val label: String,
    val path: String,
    val createdAtMs: Long,
)

data class VaultSnapshot(
    val id: Long,
    val folderId: Long,
    val folderPath: String,
    val note: String,
    val archivePath: String,
    val sha256: String,
    val sizeBytes: Long,
    val createdAtMs: Long,
)

/**
 * Zero-dependency SQLite metadata store for the Game Save & Mod Snapshot Vault.
 */
class SnapshotVaultDb(context: Context) : SQLiteOpenHelper(context, "crimsonfs_vault.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE pinned_folders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                label TEXT NOT NULL,
                path TEXT NOT NULL UNIQUE,
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE snapshots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                folder_id INTEGER NOT NULL,
                folder_path TEXT NOT NULL,
                note TEXT NOT NULL,
                archive_path TEXT NOT NULL,
                sha256 TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun pinFolder(label: String, path: String): Long {
        val cv = ContentValues().apply {
            put("label", label)
            put("path", path)
            put("created_at_ms", System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict("pinned_folders", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun unpinFolder(id: Long) {
        writableDatabase.delete("pinned_folders", "id=?", arrayOf(id.toString()))
    }

    fun listPinned(): List<PinnedFolder> {
        val out = mutableListOf<PinnedFolder>()
        readableDatabase.rawQuery("SELECT id, label, path, created_at_ms FROM pinned_folders ORDER BY created_at_ms DESC", null).use { c ->
            while (c.moveToNext()) {
                out += PinnedFolder(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))
            }
        }
        return out
    }

    fun recordSnapshot(
        folderId: Long,
        folderPath: String,
        note: String,
        archivePath: String,
        sha256: String,
        sizeBytes: Long,
    ): Long {
        val cv = ContentValues().apply {
            put("folder_id", folderId)
            put("folder_path", folderPath)
            put("note", note)
            put("archive_path", archivePath)
            put("sha256", sha256)
            put("size_bytes", sizeBytes)
            put("created_at_ms", System.currentTimeMillis())
        }
        return writableDatabase.insert("snapshots", null, cv)
    }

    fun listSnapshots(): List<VaultSnapshot> {
        val out = mutableListOf<VaultSnapshot>()
        readableDatabase.rawQuery(
            "SELECT id, folder_id, folder_path, note, archive_path, sha256, size_bytes, created_at_ms FROM snapshots ORDER BY created_at_ms DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out += VaultSnapshot(
                    id = c.getLong(0),
                    folderId = c.getLong(1),
                    folderPath = c.getString(2),
                    note = c.getString(3),
                    archivePath = c.getString(4),
                    sha256 = c.getString(5),
                    sizeBytes = c.getLong(6),
                    createdAtMs = c.getLong(7),
                )
            }
        }
        return out
    }

    fun deleteSnapshot(id: Long) {
        writableDatabase.delete("snapshots", "id=?", arrayOf(id.toString()))
    }
}
