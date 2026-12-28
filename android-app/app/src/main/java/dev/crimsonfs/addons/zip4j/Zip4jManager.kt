package dev.crimsonfs.addons.zip4j

import dev.crimsonfs.core.FileOps
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class SplitPartPreset(val label: String, val bytes: Long?) {
    NONE("Single file (no split)", null),
    MB_100("100 MB parts", 100L * 1024L * 1024L),
    MB_500("500 MB parts", 500L * 1024L * 1024L),
    GB_1("1 GB parts", 1024L * 1024L * 1024L),
    FAT32_SAFE("4 GB - 1 B (FAT32 safe)", 4_294_967_295L),
}

sealed interface Zip4jResult<out T> {
    data class Ok<T>(val value: T) : Zip4jResult<T>
    data class Error(val message: String, val wrongPassword: Boolean = false) : Zip4jResult<Nothing>
}

/**
 * Pure JVM/Android wrapper over Apache-2.0 `zip4j:2.12.0`.
 * - Always encrypts with AES-256 (never silently falls back to ZipCrypto).
 * - Validates canonical destination paths against zip-slip before extracting.
 * - Mutates existing archives atomically via a sibling `.crimson.tmp` copy.
 */
object Zip4jManager {
    private const val MIN_SPLIT_BYTES = 65_536L

    fun isEncrypted(archiveFile: File): Boolean = runCatching {
        ZipFile(archiveFile).isEncrypted
    }.getOrDefault(false)

    fun isSplitArchive(archiveFile: File): Boolean = runCatching {
        ZipFile(archiveFile).isSplitArchive
    }.getOrDefault(false)

    /**
     * Create a new AES-256 encrypted ZIP (or unencrypted split ZIP when `password == null`).
     */
    fun createZip(
        outFile: File,
        sources: List<File>,
        password: CharArray?,
        splitPartBytes: Long? = null,
    ): Zip4jResult<File> {
        val validSources = sources.filter { it.exists() }
        if (validSources.isEmpty()) return Zip4jResult.Error("No source files selected.")
        if (splitPartBytes != null && splitPartBytes < MIN_SPLIT_BYTES) {
            return Zip4jResult.Error("Split part size must be at least 64 KiB.")
        }
        val params = ZipParameters().apply {
            compressionMethod = CompressionMethod.DEFLATE
            compressionLevel = CompressionLevel.NORMAL
            if (password != null && password.isNotEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            } else {
                isEncryptFiles = false
            }
        }
        return try {
            val isSplit = splitPartBytes != null
            val target = if (isSplit) outFile else File(outFile.parentFile, "${outFile.name}.crimson.tmp")
            if (target.exists() && !isSplit) target.delete()
            if (isSplit && outFile.exists()) outFile.delete()

            val zf = if (password != null && password.isNotEmpty()) {
                ZipFile(target, password)
            } else {
                ZipFile(target)
            }

            if (isSplit) {
                val files = validSources.filter { it.isFile }
                val dirs = validSources.filter { it.isDirectory }
                if (dirs.isEmpty()) {
                    zf.createSplitZipFile(files, params, true, splitPartBytes!!)
                } else {
                    // Stage combined file list cleanly for split archive creation.
                    val flattened = mutableListOf<File>()
                    flattened.addAll(files)
                    for (d in dirs) {
                        for (child in d.walkTopDown()) {
                            if (child.isFile) flattened.add(child)
                        }
                    }
                    if (flattened.isEmpty()) return Zip4jResult.Error("Selected folders contain no files.")
                    zf.createSplitZipFile(flattened, params, true, splitPartBytes!!)
                }
                Zip4jResult.Ok(outFile)
            } else {
                for (src in validSources) {
                    if (src.isDirectory) zf.addFolder(src, params) else zf.addFile(src, params)
                }
                if (outFile.exists()) outFile.delete()
                if (!target.renameTo(outFile)) {
                    target.delete()
                    return Zip4jResult.Error("Failed to commit archive '${outFile.name}'.")
                }
                Zip4jResult.Ok(outFile)
            }
        } catch (e: ZipException) {
            if (splitPartBytes == null) File(outFile.parentFile, "${outFile.name}.crimson.tmp").delete()
            Zip4jResult.Error(e.message ?: "Failed to create ZIP archive.")
        } catch (e: Exception) {
            if (splitPartBytes == null) File(outFile.parentFile, "${outFile.name}.crimson.tmp").delete()
            Zip4jResult.Error(e.message ?: "Unexpected error creating ZIP archive.")
        }
    }

    /**
     * Extract a password-protected or split ZIP archive with zip-slip validation
     * and honest wrong-password detection.
     */
    fun extractZip(
        archiveFile: File,
        destDir: File,
        password: CharArray? = null,
    ): Zip4jResult<Int> {
        return try {
            if (!destDir.exists() && !destDir.mkdirs()) {
                return Zip4jResult.Error("Cannot create destination directory.")
            }
            val destCanonical = destDir.canonicalPath
            val zf = if (password != null) ZipFile(archiveFile, password) else ZipFile(archiveFile)
            val headers = zf.fileHeaders
            for (h in headers) {
                val entryName = h.fileName.replace('\\', '/')
                if (entryName.startsWith("/") || entryName.contains("..") && entryName.split('/').any { it == ".." }) {
                    return Zip4jResult.Error("Blocked unsafe archive entry (zip-slip): $entryName")
                }
                val resolved = File(destDir, entryName).canonicalPath
                if (!FileOps.isSameOrDescendant(destCanonical, resolved)) {
                    return Zip4jResult.Error("Blocked unsafe archive entry escaping destination: $entryName")
                }
            }
            zf.extractAll(destDir.absolutePath)
            Zip4jResult.Ok(headers.size)
        } catch (e: ZipException) {
            val wrongPw = e.type == ZipException.Type.WRONG_PASSWORD ||
                (e.message?.contains("Wrong password", ignoreCase = true) == true)
            if (wrongPw) {
                Zip4jResult.Error("Incorrect password. Please try again.", wrongPassword = true)
            } else {
                Zip4jResult.Error(e.message ?: "ZIP extraction failed.")
            }
        } catch (e: Exception) {
            Zip4jResult.Error(e.message ?: "Unexpected extraction error.")
        }
    }

    /**
     * Atomically mutate a non-split `.zip`/`.mcpack`/`.mcaddon` via a sibling `.crimson.tmp` copy.
     */
    private fun mutateAtomically(
        archiveFile: File,
        password: CharArray? = null,
        block: (ZipFile) -> Unit,
    ): Zip4jResult<Unit> {
        if (!archiveFile.isFile) return Zip4jResult.Error("Archive file not found.")
        val probe = ZipFile(archiveFile)
        if (probe.isSplitArchive) {
            return Zip4jResult.Error("Split ZIP archives cannot be edited in place (ZIP specification limit).")
        }
        val tmp = File(archiveFile.parentFile, "${archiveFile.name}.crimson.tmp")
        return try {
            FileInputStream(archiveFile).use { inp ->
                FileOutputStream(tmp).use { out ->
                    inp.copyTo(out, 256 * 1024)
                    out.fd.sync()
                }
            }
            val zf = if (password != null && password.isNotEmpty()) ZipFile(tmp, password) else ZipFile(tmp)
            block(zf)
            if (!zf.isValidZipFile) {
                tmp.delete()
                return Zip4jResult.Error("Modified archive failed integrity validation.")
            }
            if (!tmp.renameTo(archiveFile)) {
                if (archiveFile.delete() && tmp.renameTo(archiveFile)) {
                    Zip4jResult.Ok(Unit)
                } else {
                    tmp.delete()
                    Zip4jResult.Error("Could not commit edited archive.")
                }
            } else {
                Zip4jResult.Ok(Unit)
            }
        } catch (e: ZipException) {
            tmp.delete()
            val wrongPw = e.type == ZipException.Type.WRONG_PASSWORD
            Zip4jResult.Error(
                if (wrongPw) "Incorrect password for encrypted archive." else (e.message ?: "In-place edit failed."),
                wrongPassword = wrongPw,
            )
        } catch (e: Exception) {
            tmp.delete()
            Zip4jResult.Error(e.message ?: "In-place edit failed.")
        }
    }

    fun addFileInPlace(
        archiveFile: File,
        entryName: String,
        sourceFile: File,
        password: CharArray? = null,
    ): Zip4jResult<Unit> {
        val cleanEntry = entryName.replace('\\', '/').trimStart('/')
        if (cleanEntry.isEmpty() || cleanEntry.split('/').any { it == ".." }) {
            return Zip4jResult.Error("Invalid archive entry path.")
        }
        return mutateAtomically(archiveFile, password) { zf ->
            val params = ZipParameters().apply {
                fileNameInZip = cleanEntry
                compressionMethod = CompressionMethod.DEFLATE
                if (password != null && password.isNotEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            zf.addFile(sourceFile, params)
        }
    }

    fun replaceEntryBytesInPlace(
        archiveFile: File,
        entryName: String,
        content: ByteArray,
        password: CharArray? = null,
    ): Zip4jResult<Unit> {
        val cleanEntry = entryName.replace('\\', '/').trimStart('/')
        if (cleanEntry.isEmpty() || cleanEntry.split('/').any { it == ".." }) {
            return Zip4jResult.Error("Invalid archive entry path.")
        }
        return mutateAtomically(archiveFile, password) { zf ->
            val existing = zf.getFileHeader(cleanEntry)
            if (existing != null) {
                zf.removeFile(existing)
            }
            val params = ZipParameters().apply {
                fileNameInZip = cleanEntry
                compressionMethod = CompressionMethod.DEFLATE
                if (password != null && password.isNotEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            zf.addStream(ByteArrayInputStream(content), params)
        }
    }

    fun removeEntryInPlace(
        archiveFile: File,
        entryName: String,
        password: CharArray? = null,
    ): Zip4jResult<Unit> {
        val cleanEntry = entryName.replace('\\', '/').trimStart('/')
        return mutateAtomically(archiveFile, password) { zf ->
            zf.removeFile(cleanEntry)
        }
    }

    fun readEntryBytes(
        archiveFile: File,
        entryName: String,
        maxBytes: Int = 2 * 1024 * 1024,
        password: CharArray? = null,
    ): Zip4jResult<ByteArray> {
        return try {
            val zf = if (password != null && password.isNotEmpty()) ZipFile(archiveFile, password) else ZipFile(archiveFile)
            val header = zf.getFileHeader(entryName.replace('\\', '/').trimStart('/'))
                ?: return Zip4jResult.Error("Entry not found: $entryName")
            if (header.uncompressedSize > maxBytes) {
                return Zip4jResult.Error("Entry exceeds ${maxBytes / (1024 * 1024)} MiB inline edit limit.")
            }
            val bytes = zf.getInputStream(header).use { it.readBytes() }
            Zip4jResult.Ok(bytes)
        } catch (e: ZipException) {
            val wrongPw = e.type == ZipException.Type.WRONG_PASSWORD
            Zip4jResult.Error(
                if (wrongPw) "Incorrect password." else (e.message ?: "Could not read entry."),
                wrongPassword = wrongPw,
            )
        } catch (e: Exception) {
            Zip4jResult.Error(e.message ?: "Could not read entry.")
        }
    }
}
