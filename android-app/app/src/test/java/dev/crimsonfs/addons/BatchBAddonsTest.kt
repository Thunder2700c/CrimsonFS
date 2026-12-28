package dev.crimsonfs.addons

import dev.crimsonfs.addons.media.TextureDecoder
import dev.crimsonfs.addons.storage.DuplicateFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class BatchBAddonsTest {
    @Test
    fun `TextureDecoder decodes uncompressed 32-bit TGA accurately`() {
        val buf = ByteBuffer.allocate(18 + 8).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0) // id len
        buf.put(0) // color map
        buf.put(2) // uncompressed true-color
        buf.put(ByteArray(9))
        buf.putShort(2) // width
        buf.putShort(1) // height
        buf.put(32) // bpp
        buf.put(0x20) // top-left origin
        // Pixel 0: BGRA = red opaque (0,0,255,255)
        buf.put(0).put(0).put(0xFF.toByte()).put(0xFF.toByte())
        // Pixel 1: BGRA = green semi (0,255,0,128)
        buf.put(0).put(0xFF.toByte()).put(0).put(0x80.toByte())

        val tex = TextureDecoder.decodeTga(buf.array())
        assertEquals(2, tex.width)
        assertEquals(1, tex.height)
        assertEquals(0xFFFF0000.toInt(), tex.argbPixels[0])
        assertEquals(0x8000FF00.toInt(), tex.argbPixels[1])
    }

    @Test
    fun `TextureDecoder decodes DDS DXT1 4x4 block`() {
        val buf = ByteBuffer.allocate(128 + 8).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("DDS ".toByteArray(Charsets.US_ASCII))
        buf.putInt(124) // header size
        buf.putInt(0) // flags
        buf.putInt(4) // height
        buf.putInt(4) // width
        buf.position(80)
        buf.putInt(0x4) // DDPF_FOURCC
        buf.put("DXT1".toByteArray(Charsets.US_ASCII))
        buf.position(128)
        // c0 = pure red RGB565 (0xF800), c1 = pure blue RGB565 (0x001F), all pixels use index 0
        buf.putShort(0xF800.toShort())
        buf.putShort(0x001F.toShort())
        buf.putInt(0)

        val tex = TextureDecoder.decodeDds(buf.array())
        assertEquals(4, tex.width)
        assertEquals(4, tex.height)
        assertTrue(tex.formatLabel.contains("BC1"))
        assertEquals(0xFFFF0000.toInt(), tex.argbPixels[0])
        assertEquals(0xFFFF0000.toInt(), tex.argbPixels[15])
    }

    @Test
    fun `DuplicateFinder groups by size then SHA-256 and skips non-matching collisions`() {
        val dir = Files.createTempDirectory("crimson_dupes_").toFile()
        try {
            File(dir, "a.bin").writeText("SAME12")
            File(dir, "b.bin").writeText("SAME12")
            File(dir, "same_size_diff.bin").writeText("DIFF12")
            File(dir, "unique_len.bin").writeText("UNIQUE_LONG")

            val groups = DuplicateFinder.scan(dir)
            assertEquals(1, groups.size)
            assertEquals(2, groups[0].files.size)
            assertEquals(6L, groups[0].sizeBytes)
            assertEquals(6L, groups[0].reclaimableBytes)
        } finally {
            dir.deleteRecursively()
        }
    }
}
