package dev.crimsonfs.addons

import dev.crimsonfs.addons.bedrock.BedrockManifestValidator
import dev.crimsonfs.addons.inspectors.Checksums
import dev.crimsonfs.addons.zip4j.Zip4jManager
import dev.crimsonfs.addons.zip4j.Zip4jResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BatchAAddonsTest {
    @Test
    fun `BedrockManifestValidator flags duplicate UUIDs and missing script entry`() {
        val badManifest = """
            {
              "format_version": 2,
              "header": {
                "name": "Test Pack",
                "uuid": "11111111-1111-4111-8111-111111111111",
                "version": [1, 0, 0]
              },
              "modules": [
                {
                  "type": "script",
                  "uuid": "11111111-1111-4111-8111-111111111111",
                  "version": [1, 0, 0],
                  "entry": "scripts/main.js"
                }
              ]
            }
        """.trimIndent()
        val report = BedrockManifestValidator.validate(badManifest, setOf("manifest.json"))
        assertFalse(report.isValid)
        assertTrue(report.issues.any { it.message.contains("Duplicate UUID") })
        assertTrue(report.issues.any { it.message.contains("scripts/main.js") })
    }

    @Test
    fun `BedrockManifestValidator regenerates fresh UUIDs and rewrites matching dependencies`() {
        val validManifest = """
            {
              "format_version": 2,
              "header": {
                "name": "My Addon",
                "uuid": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                "version": [1, 2, 3]
              },
              "modules": [
                {
                  "type": "resources",
                  "uuid": "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                  "version": [1, 2, 3]
                }
              ],
              "dependencies": [
                {
                  "uuid": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                  "version": [1, 2, 3]
                }
              ]
            }
        """.trimIndent()
        val (updated, map) = BedrockManifestValidator.regenerateUuidsAndBump(validManifest, bumpPatch = true)
        val newHeader = map["aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"]!!
        assertNotEquals("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", newHeader)
        val report = BedrockManifestValidator.validate(updated, setOf("manifest.json", "textures/a.png"))
        assertEquals(newHeader, report.headerUuid)
        assertEquals("[1.2.4]", report.headerVersion)
        assertTrue(updated.contains("\"uuid\": \"$newHeader\""))
        assertFalse(updated.contains("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))
    }

    @Test
    fun `Checksums computes known CRC32 MD5 SHA1 SHA256 for abc`() {
        val tmp = Files.createTempFile("crimson_sum_", ".txt").toFile()
        try {
            tmp.writeText("abc")
            val sums = Checksums.compute(tmp)
            assertEquals("352441c2", sums.crc32)
            assertEquals("900150983cd24fb0d6963f7d28e17f72", sums.md5)
            assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", sums.sha1)
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sums.sha256)
            assertEquals("SHA-256", Checksums.matchesExpected(sums, sums.sha256.uppercase()))
            assertEquals("", Checksums.matchesExpected(sums, "deadbeef"))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `Zip4jManager AES-256 round-trip, wrong password rejection, and in-place entry replace`() {
        val dir = Files.createTempDirectory("crimson_zip4j_").toFile()
        try {
            val src = File(dir, "manifest.json").apply { writeText("{\"v\":1}") }
            val encZip = File(dir, "secret.zip")
            val pw = "Crimson!2026".toCharArray()
            val createRes = Zip4jManager.createZip(encZip, listOf(src), pw)
            assertTrue(createRes is Zip4jResult.Ok)
            assertTrue(Zip4jManager.isEncrypted(encZip))

            val badExt = Zip4jManager.extractZip(encZip, File(dir, "bad"), "WrongPw".toCharArray())
            assertTrue(badExt is Zip4jResult.Error && badExt.wrongPassword)

            val okDir = File(dir, "ok")
            val okExt = Zip4jManager.extractZip(encZip, okDir, pw)
            assertTrue(okExt is Zip4jResult.Ok)
            assertEquals("{\"v\":1}", File(okDir, "manifest.json").readText())

            // In-place atomic replace on encrypted archive
            val repRes = Zip4jManager.replaceEntryBytesInPlace(encZip, "manifest.json", "{\"v\":2}".encodeToByteArray(), pw)
            assertTrue(repRes is Zip4jResult.Ok)
            val readBack = Zip4jManager.readEntryBytes(encZip, "manifest.json", password = pw)
            assertTrue(readBack is Zip4jResult.Ok)
            assertEquals("{\"v\":2}", (readBack as Zip4jResult.Ok).value.decodeToString())
        } finally {
            dir.deleteRecursively()
        }
    }
}
