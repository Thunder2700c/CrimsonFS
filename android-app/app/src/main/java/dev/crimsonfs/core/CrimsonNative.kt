package dev.crimsonfs.core

import org.json.JSONArray
import org.json.JSONObject

enum class FileKind(val code: Int) {
    REGULAR_FILE(0),
    ZIP_ARCHIVE(1),
    MINECRAFT_PACK(2),
    MINECRAFT_ADDON(3),
    MINECRAFT_WORLD(4),
    MINECRAFT_TEMPLATE(5),
    OTHER_ARCHIVE(6);

    val isMinecraftDirect: Boolean
        get() = this == MINECRAFT_PACK || this == MINECRAFT_ADDON ||
            this == MINECRAFT_WORLD || this == MINECRAFT_TEMPLATE

    val isArchive: Boolean
        get() = this == ZIP_ARCHIVE || this == OTHER_ARCHIVE || isMinecraftDirect

    companion object {
        fun fromCode(code: Int): FileKind = entries.firstOrNull { it.code == code } ?: REGULAR_FILE

        /**
         * Pure-Kotlin mirror fallback ONLY used if the native library fails to load in tests.
         * Production classification ALWAYS routes through Blood `crimson_classify_path`.
         */
        fun fallbackClassify(path: String): FileKind {
            val lower = path.substringAfterLast('/').substringAfterLast('\\').lowercase()
            // Strict rule: `.zip` ALWAYS wins (even `addon.mcpack.zip`).
            if (lower.endsWith(".zip")) return ZIP_ARCHIVE
            if (lower.endsWith(".mcpack")) return MINECRAFT_PACK
            if (lower.endsWith(".mcaddon")) return MINECRAFT_ADDON
            if (lower.endsWith(".mcworld")) return MINECRAFT_WORLD
            if (lower.endsWith(".mctemplate")) return MINECRAFT_TEMPLATE
            if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.zst") || lower.endsWith(".tar.xz") ||
                lower.endsWith(".tar.lz4") || lower.endsWith(".tar") || lower.endsWith(".7z") ||
                lower.endsWith(".iso") || lower.endsWith(".gz") || lower.endsWith(".zst") ||
                lower.endsWith(".xz") || lower.endsWith(".lz4") || lower.endsWith(".snappy")
            ) return OTHER_ARCHIVE
            return REGULAR_FILE
        }
    }
}

enum class ConflictPolicy(val code: Int, val label: String) {
    OVERWRITE(0, "Overwrite"),
    SKIP(1, "Skip"),
    RENAME(2, "Rename"),
    ABORT(3, "Abort"),
}

enum class OutputFormat(val code: Int, val extension: String, val label: String) {
    ZIP(0, ".zip", "ZIP (ZIP64)"),
    TAR(1, ".tar", "TAR"),
    TAR_GZ(2, ".tar.gz", "TAR.GZ"),
    TAR_ZST(3, ".tar.zst", "TAR.ZST"),
    TAR_XZ(4, ".tar.xz", "TAR.XZ"),
    TAR_LZ4(5, ".tar.lz4", "TAR.LZ4"),
}

data class ArchiveEntry(
    val path: String,
    val sizeBytes: Long,
    val isDir: Boolean,
    val isSymlink: Boolean,
)

data class ArchiveListPage(
    val entries: List<ArchiveEntry>,
    val nextOffset: Long,
    val hasMore: Boolean,
    val truncated: Boolean,
)

data class ArchiveSummary(
    val entryCount: Long,
    val totalUncompressedBytes: Long,
    val largestEntryBytes: Long,
    val hasEntryOver4GiB: Boolean,
)

data class ProgressSnapshot(
    val currentPath: String,
    val entryBytes: Long,
    val entryTotal: Long,
    val totalBytes: Long,
    val chunksRead: Long,
)

object CrimsonNative {
    @Volatile
    var isLoaded: Boolean = false
        private set

    init {
        isLoaded = try {
            System.loadLibrary("crimson_jni")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun nativeClassifyPath(pathUtf8: ByteArray): Int
    external fun nativeCancelCreate(): Long
    external fun nativeCancelSet(handle: Long, cancelled: Boolean)
    external fun nativeCancelDestroy(handle: Long)
    external fun nativeProgressCreate(): Long
    external fun nativeProgressRead(handle: Long, outStats: LongArray): String?
    external fun nativeProgressDestroy(handle: Long)
    external fun nativeStreamInspect(archivePathUtf8: ByteArray, outStats: LongArray): Int
    external fun nativeStreamListJson(archivePathUtf8: ByteArray): String?
    external fun nativeStreamListPageJson(archivePathUtf8: ByteArray, offset: Long, limit: Long): String?
    external fun nativeStreamTestArchive(archivePathUtf8: ByteArray, cancelHandle: Long, outBytes: LongArray): Int
    external fun nativeStreamExtract(
        archivePathUtf8: ByteArray,
        destDirUtf8: ByteArray,
        policyCode: Int,
        cancelHandle: Long,
        progressHandle: Long,
        outStats: LongArray,
    ): Int
    external fun nativeStreamCreateArchive(
        outPathUtf8: ByteArray,
        formatCode: Int,
        manifestUtf8: ByteArray,
        cancelHandle: Long,
        progressHandle: Long,
        outBytes: LongArray,
    ): Int

    fun classify(path: String): FileKind {
        if (!isLoaded) return FileKind.fallbackClassify(path)
        val code = nativeClassifyPath(path.encodeToByteArray())
        return if (code >= 0) FileKind.fromCode(code) else FileKind.REGULAR_FILE
    }

    fun inspectArchive(path: String): ArchiveSummary? {
        if (!isLoaded) return null
        val stats = LongArray(4)
        val rc = nativeStreamInspect(path.encodeToByteArray(), stats)
        if (rc != 0) return null
        return ArchiveSummary(
            entryCount = stats[0],
            totalUncompressedBytes = stats[1],
            largestEntryBytes = stats[2],
            hasEntryOver4GiB = stats[3] != 0L,
        )
    }

    fun listEntries(path: String): List<ArchiveEntry> {
        if (!isLoaded) return emptyList()
        val raw = nativeStreamListJson(path.encodeToByteArray()) ?: return emptyList()
        val arr = JSONArray(raw)
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    ArchiveEntry(
                        path = obj.getString("path"),
                        sizeBytes = obj.getLong("size"),
                        isDir = obj.getBoolean("isDir"),
                        isSymlink = obj.getBoolean("isSymlink"),
                    ),
                )
            }
        }
    }

    fun listEntriesPage(path: String, offset: Long = 0L, limit: Long = 2000L): ArchiveListPage? {
        if (!isLoaded) return null
        val raw = nativeStreamListPageJson(path.encodeToByteArray(), offset, limit) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.getJSONArray("entries")
            val entries = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        ArchiveEntry(
                            path = obj.getString("path"),
                            sizeBytes = obj.getLong("size"),
                            isDir = obj.getBoolean("isDir"),
                            isSymlink = obj.getBoolean("isSymlink"),
                        ),
                    )
                }
            }
            ArchiveListPage(
                entries = entries,
                nextOffset = root.optLong("nextOffset", offset + entries.size),
                hasMore = root.optBoolean("hasMore", false),
                truncated = root.optBoolean("truncated", false),
            )
        }.getOrNull()
    }

    fun readProgress(progressHandle: Long): ProgressSnapshot? {
        if (!isLoaded || progressHandle == 0L) return null
        val stats = LongArray(4)
        val path = nativeProgressRead(progressHandle, stats) ?: ""
        return ProgressSnapshot(
            currentPath = path,
            entryBytes = stats[0],
            entryTotal = stats[1],
            totalBytes = stats[2],
            chunksRead = stats[3],
        )
    }
}
