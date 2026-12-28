package dev.crimsonfs.addons.inspectors

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.CRC32

data class FileChecksums(
    val crc32: String,
    val md5: String,
    val sha1: String,
    val sha256: String,
)

/**
 * Pure-JVM streaming checksum calculator (fixed 256 KiB chunk buffer — safe on 100 GB+ files).
 */
object Checksums {
    private const val CHUNK_SIZE = 256 * 1024

    fun compute(file: File, isCancelled: () -> Boolean = { false }): FileChecksums {
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(CHUNK_SIZE)
        FileInputStream(file).use { inp ->
            while (true) {
                if (isCancelled()) throw InterruptedException("Checksum cancelled.")
                val n = inp.read(buf)
                if (n <= 0) break
                crc.update(buf, 0, n)
                md5.update(buf, 0, n)
                sha1.update(buf, 0, n)
                sha256.update(buf, 0, n)
            }
        }
        return FileChecksums(
            crc32 = "%08x".format(crc.value),
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex(),
        )
    }

    fun sha256Only(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(CHUNK_SIZE)
        FileInputStream(file).use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    fun matchesExpected(actual: FileChecksums, expectedRaw: String): String? {
        val clean = expectedRaw.trim().lowercase().replace(":", "").replace(" ", "")
        if (clean.isEmpty()) return null
        return when (clean) {
            actual.crc32 -> "CRC32"
            actual.md5 -> "MD5"
            actual.sha1 -> "SHA-1"
            actual.sha256 -> "SHA-256"
            else -> ""
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
