package dev.crimsonfs.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileCategory(val contentType: Int) {
    FOLDER(0),
    AUDIO(1),
    VIDEO(2),
    IMAGE(3),
    ARCHIVE_ZIP(4),
    ARCHIVE_OTHER(5),
    MINECRAFT(6),
    APK(7),
    CODE_CONFIG(8),
    GENERIC(9),
}

data class StemAndExt(val stem: String, val ext: String)

/**
 * Pure, JVM-testable filesystem & formatting helpers (never invoked on Compose UI thread).
 */
object FileOps {
    /**
     * Split filename into `(stem, finalExtWithDot)`.
     * Preserves double extensions strictly: `addon.mcpack.zip` -> `("addon.mcpack", ".zip")`.
     * Dotfiles like `.gitignore` return `(".gitignore", "")`.
     */
    fun splitStemAndExt(name: String): StemAndExt {
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.length - 1) {
            return StemAndExt(stem = name, ext = "")
        }
        return StemAndExt(
            stem = name.substring(0, lastDot),
            ext = name.substring(lastDot),
        )
    }

    /**
     * Returns true if `destDirPath` equals `srcPath` or is nested inside `srcPath`.
     * Uses normalized slash boundaries so `/Download2` is NOT treated as inside `/Download`.
     */
    fun isSameOrDescendant(srcPath: String, destDirPath: String): Boolean {
        val s = normalizePosix(srcPath)
        val d = normalizePosix(destDirPath)
        if (s == d) return true
        if (s == "/") return d.startsWith("/")
        return d.startsWith("$s/")
    }

    fun normalizePosix(path: String): String {
        val raw = path.replace('\\', '/')
        val leadingSlash = raw.startsWith("/")
        val parts = ArrayDeque<String>()
        for (seg in raw.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> {}
                seg == ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(seg)
            }
        }
        val joined = parts.joinToString("/")
        return if (leadingSlash) "/$joined" else joined
    }

    /**
     * Generate an auto-numbered sibling filename that avoids collisions while keeping
     * the final extension intact (`addon.mcpack.zip` -> `addon.mcpack (1).zip`).
     */
    fun autoNumberedName(desiredName: String, exists: (String) -> Boolean): String {
        if (!exists(desiredName)) return desiredName
        val (stem, ext) = splitStemAndExt(desiredName)
        var n = 1
        while (true) {
            val candidate = "$stem ($n)$ext"
            if (!exists(candidate)) return candidate
            n++
        }
    }

    fun classifyCategory(name: String, isDir: Boolean, kind: FileKind): FileCategory {
        if (isDir) return FileCategory.FOLDER
        if (kind == FileKind.ZIP_ARCHIVE) return FileCategory.ARCHIVE_ZIP
        if (kind.isMinecraftDirect) return FileCategory.MINECRAFT
        if (kind == FileKind.OTHER_ARCHIVE) return FileCategory.ARCHIVE_OTHER
        val ext = splitStemAndExt(name).ext.lowercase(Locale.ROOT).removePrefix(".")
        return when (ext) {
            "mp3", "flac", "wav", "ogg", "m4a", "aac", "opus", "wma" -> FileCategory.AUDIO
            "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp" -> FileCategory.VIDEO
            "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "heic", "avif" -> FileCategory.IMAGE
            "apk", "apks", "apkm", "xapk" -> FileCategory.APK
            "txt", "md", "json", "xml", "yml", "yaml", "toml", "ini", "cfg", "conf",
            "properties", "lua", "kt", "java", "c", "h", "cpp", "py", "js", "ts", "sh", "blood", "log",
            -> FileCategory.CODE_CONFIG
            else -> FileCategory.GENERIC
        }
    }

    /**
     * Content-based UTF-8 / binary sniffer (similar to `git` / `file`).
     * Works for ANY extension (or extensionless files like `Makefile`, `.env`, `LICENSE`, `*.xyz`).
     * Rejects empty NUL-containing binary payloads and excessive control bytes.
     */
    fun isLikelyTextBytes(sample: ByteArray, length: Int = sample.size): Boolean {
        val len = length.coerceIn(0, sample.size)
        if (len == 0) return true
        var controlCount = 0
        for (i in 0 until len) {
            val b = sample[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D && b != 0x0C) {
                controlCount++
            }
        }
        return (controlCount * 20) <= len
    }

    /**
     * Inspect up to the first 8 KiB on disk (call strictly off the main thread).
     */
    fun isLikelyTextFile(file: File, maxSampleBytes: Int = 8192): Boolean {
        if (!file.isFile || !file.canRead()) return false
        if (file.length() == 0L) return true
        return runCatching {
            file.inputStream().use { inp ->
                val buf = ByteArray(minOf(maxSampleBytes.toLong(), file.length()).toInt())
                val n = inp.read(buf)
                if (n <= 0) true else isLikelyTextBytes(buf, n)
            }
        }.getOrDefault(false)
    }

    fun isEditableText(name: String): Boolean {
        val ext = splitStemAndExt(name).ext.lowercase(Locale.ROOT).removePrefix(".")
        return ext in setOf(
            "txt", "md", "json", "xml", "yml", "yaml", "toml", "ini", "cfg", "conf",
            "properties", "lua", "kt", "java", "c", "h", "py", "js", "sh", "blood", "log",
        )
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 0L -> "0 B"
        bytes >= 1_099_511_627_776L -> String.format(Locale.US, "%.2f TB", bytes / 1_099_511_627_776.0)
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun formatDuration(totalSeconds: Long): String {
        val sec = totalSeconds.coerceAtLeast(0L)
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    const val PRE_SCAN_SKIP_THRESHOLD_BYTES: Long = 512L * 1024L * 1024L // 512 MiB

    /**
     * Avoid decompressing huge sequential compressed streams twice (once in `inspectArchive`,
     * once during extraction). ZIP/ZIP64, 7z, ISO, TAR, and small archives still pre-scan.
     */
    fun shouldSkipPreScan(archivePath: String, fileSizeBytes: Long): Boolean {
        if (fileSizeBytes <= PRE_SCAN_SKIP_THRESHOLD_BYTES) return false
        val name = archivePath.substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.ROOT)
        val sequentialSuffixes = listOf(
            ".tar.gz", ".tgz", ".tar.xz", ".txz", ".tar.zst", ".tar.lz4",
            ".tar.bz2", ".tbz2", ".gz", ".xz", ".zst", ".lz4", ".bz2",
        )
        return sequentialSuffixes.any { name.endsWith(it) }
    }

    private val dateFmtThreadLocal = ThreadLocal.withInitial {
        SimpleDateFormat("MMM d", Locale.US)
    }

    fun formatShortDate(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return dateFmtThreadLocal.get()!!.format(Date(epochMs))
    }

    /**
     * Format clean human-readable breadcrumb segments, collapsing `/storage/emulated/0`
     * into `Internal Storage`.
     */
    fun buildBreadcrumbs(currentDir: String, internalRoot: String): List<Pair<String, String>> {
        val normCur = normalizePosix(currentDir)
        val normRoot = normalizePosix(internalRoot)
        if (normCur == normRoot) {
            return listOf("Internal Storage" to normRoot)
        }
        if (normCur.startsWith("$normRoot/")) {
            val rel = normCur.removePrefix("$normRoot/")
            val crumbs = mutableListOf("Internal Storage" to normRoot)
            var acc = normRoot
            for (seg in rel.split('/').filter { it.isNotEmpty() }) {
                acc = "$acc/$seg"
                crumbs += seg to acc
            }
            return crumbs
        }
        val crumbs = mutableListOf<Pair<String, String>>()
        var acc = ""
        for (seg in normCur.split('/').filter { it.isNotEmpty() }) {
            acc = "$acc/$seg"
            crumbs += seg to acc
        }
        return if (crumbs.isEmpty()) listOf("/" to "/") else crumbs
    }

    fun isArchiveBrowseable(kind: FileKind): Boolean =
        kind == FileKind.ZIP_ARCHIVE || kind == FileKind.OTHER_ARCHIVE || kind.isMinecraftDirect

    fun uniqueSiblingFile(parent: File, desiredName: String): File =
        File(parent, autoNumberedName(desiredName) { File(parent, it).exists() })

    /**
     * Resolve parent folder for Back / Up navigation.
     * Stops cleanly at `internalRoot` so users never land in unreadable `/storage/emulated`.
     */
    fun parentDirOf(currentDir: String, internalRoot: String): String? {
        val cur = normalizePosix(currentDir)
        val root = normalizePosix(internalRoot)
        if (cur == root || cur == "/") return null
        val slash = cur.lastIndexOf('/')
        if (slash <= 0) return null
        val parent = cur.substring(0, slash)
        // Guard against escaping from `/storage/emulated/0` into unreadable `/storage/emulated`.
        if (cur.startsWith("$root/") && parent.length < root.length) return root
        return parent
    }

    /**
     * Group flat archive entries into ZArchiver-style single-folder view at `currentPrefix`.
     * `currentPrefix` is `""` at archive root, or `"textures/blocks/"` inside subfolders.
     */
    fun buildArchiveFolderView(
        entries: List<ArchiveEntry>,
        currentPrefix: String,
    ): List<ArchiveBrowserRow> {
        val normPrefix = currentPrefix.replace('\\', '/').trimStart('/').let {
            if (it.isEmpty() || it.endsWith("/")) it else "$it/"
        }
        val folders = linkedMapOf<String, Pair<Int, Long>>() // name -> (itemCount, totalBytes)
        val files = mutableListOf<ArchiveBrowserRow>()

        for (e in entries) {
            val clean = e.path.replace('\\', '/').trimStart('/')
            if (clean.isEmpty() || !clean.startsWith(normPrefix)) continue
            val rest = clean.removePrefix(normPrefix)
            if (rest.isEmpty()) continue
            val slash = rest.indexOf('/')
            if (slash >= 0) {
                val folderName = rest.substring(0, slash)
                val inner = rest.substring(slash + 1)
                val prev = folders[folderName] ?: (0 to 0L)
                if (inner.isEmpty()) {
                    folders[folderName] = prev
                } else {
                    folders[folderName] = (prev.first + 1) to (prev.second + if (e.isDir) 0L else e.sizeBytes)
                }
            } else if (e.isDir) {
                folders.putIfAbsent(rest, 0 to 0L)
            } else {
                files += ArchiveBrowserRow(
                    name = rest,
                    fullPath = clean,
                    isDir = false,
                    sizeBytes = e.sizeBytes,
                    childCount = 0,
                )
            }
        }

        val folderRows = folders.entries
            .sortedBy { it.key.lowercase(Locale.ROOT) }
            .map { (name, stats) ->
                ArchiveBrowserRow(
                    name = name,
                    fullPath = "$normPrefix$name/",
                    isDir = true,
                    sizeBytes = stats.second,
                    childCount = stats.first,
                )
            }
        val fileRows = files.sortedBy { it.name.lowercase(Locale.ROOT) }
        return folderRows + fileRows
    }

    fun parentArchivePrefix(currentPrefix: String): String {
        val clean = currentPrefix.replace('\\', '/').trim('/')
        if (clean.isEmpty()) return ""
        val slash = clean.lastIndexOf('/')
        return if (slash < 0) "" else clean.substring(0, slash + 1)
    }
}

data class ArchiveBrowserRow(
    val name: String,
    val fullPath: String,
    val isDir: Boolean,
    val sizeBytes: Long,
    val childCount: Int,
)
