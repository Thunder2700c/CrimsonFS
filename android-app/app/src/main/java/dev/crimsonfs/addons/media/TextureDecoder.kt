package dev.crimsonfs.addons.media

/**
 * Compact pure-JVM decoders for game textures (`TGA` uncompressed/RLE + `DDS` RGBA/BC1/BC2/BC3).
 * Produces packed ARGB_8888 `IntArray` pixels so unit tests run on plain JUnit without Android Bitmap.
 */
data class DecodedTexture(
    val width: Int,
    val height: Int,
    val formatLabel: String,
    val argbPixels: IntArray,
)

object TextureDecoder {
    private const val MAX_DIM = 4096

    fun decode(fileName: String, bytes: ByteArray): Result<DecodedTexture> = runCatching {
        val lower = fileName.lowercase()
        when {
            lower.endsWith(".tga") -> decodeTga(bytes)
            lower.endsWith(".dds") -> decodeDds(bytes)
            else -> error("Unsupported texture format: $fileName")
        }
    }

    fun decodeTga(data: ByteArray): DecodedTexture {
        require(data.size >= 18) { "TGA header truncated." }
        val idLen = u8(data, 0)
        val colorMapType = u8(data, 1)
        val imageType = u8(data, 2)
        val width = u16le(data, 12)
        val height = u16le(data, 14)
        val bpp = u8(data, 16)
        val descriptor = u8(data, 17)
        require(colorMapType == 0) { "Color-mapped TGA files are not supported." }
        require(width in 1..MAX_DIM && height in 1..MAX_DIM) { "Invalid TGA dimensions: ${width}x$height" }
        require(bpp == 8 || bpp == 24 || bpp == 32) { "Unsupported TGA bpp: $bpp" }
        require(imageType == 2 || imageType == 3 || imageType == 10 || imageType == 11) {
            "Unsupported TGA image type: $imageType"
        }

        val bytesPerPx = bpp / 8
        var pos = 18 + idLen
        val total = width * height
        val raw = IntArray(total)

        fun readPixel(): Int {
            require(pos + bytesPerPx <= data.size) { "TGA pixel data truncated." }
            val px = when (bytesPerPx) {
                1 -> {
                    val g = u8(data, pos)
                    (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                }
                3 -> {
                    val b = u8(data, pos)
                    val g = u8(data, pos + 1)
                    val r = u8(data, pos + 2)
                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                else -> {
                    val b = u8(data, pos)
                    val g = u8(data, pos + 1)
                    val r = u8(data, pos + 2)
                    val a = u8(data, pos + 3)
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            pos += bytesPerPx
            return px
        }

        if (imageType == 2 || imageType == 3) {
            for (i in 0 until total) raw[i] = readPixel()
        } else {
            var i = 0
            while (i < total) {
                require(pos < data.size) { "TGA RLE packet truncated." }
                val header = u8(data, pos++)
                val count = (header and 0x7F) + 1
                if ((header and 0x80) != 0) {
                    val color = readPixel()
                    for (k in 0 until count) {
                        if (i >= total) break
                        raw[i++] = color
                    }
                } else {
                    for (k in 0 until count) {
                        if (i >= total) break
                        raw[i++] = readPixel()
                    }
                }
            }
        }

        val topOrigin = (descriptor and 0x20) != 0
        val out = if (topOrigin) raw else {
            IntArray(total).also { dst ->
                for (y in 0 until height) {
                    System.arraycopy(raw, (height - 1 - y) * width, dst, y * width, width)
                }
            }
        }
        val kind = if (imageType >= 10) "RLE" else "Uncompressed"
        return DecodedTexture(width, height, "TGA $kind ${bpp}-bit", out)
    }

    fun decodeDds(data: ByteArray): DecodedTexture {
        require(data.size >= 128) { "DDS header truncated." }
        require(data[0] == 'D'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == 'S'.code.toByte() && data[3] == ' '.code.toByte()) {
            "Invalid DDS magic bytes."
        }
        val height = i32le(data, 12)
        val width = i32le(data, 16)
        require(width in 1..MAX_DIM && height in 1..MAX_DIM) { "Invalid DDS dimensions: ${width}x$height" }
        val pfFlags = i32le(data, 80)
        val fourCc = String(data, 84, 4, Charsets.US_ASCII)
        val rgbBits = i32le(data, 88)
        val rMask = i32le(data, 92)
        val gMask = i32le(data, 96)
        val bMask = i32le(data, 100)
        val aMask = i32le(data, 104)

        val offset = 128
        return when {
            (pfFlags and 0x4) != 0 -> when (fourCc) {
                "DXT1" -> DecodedTexture(width, height, "DDS BC1 (DXT1)", decodeDxt(data, offset, width, height, 1))
                "DXT3" -> DecodedTexture(width, height, "DDS BC2 (DXT3)", decodeDxt(data, offset, width, height, 3))
                "DXT5" -> DecodedTexture(width, height, "DDS BC3 (DXT5)", decodeDxt(data, offset, width, height, 5))
                else -> error("Unsupported DDS FourCC '$fourCc' (only RGBA, DXT1, DXT3, DXT5 supported).")
            }
            (pfFlags and 0x40) != 0 && rgbBits == 32 -> {
                val out = IntArray(width * height)
                var pos = offset
                for (i in out.indices) {
                    require(pos + 4 <= data.size) { "DDS RGBA data truncated." }
                    val px = i32le(data, pos)
                    pos += 4
                    val r = extractMasked(px, rMask)
                    val g = extractMasked(px, gMask)
                    val b = extractMasked(px, bMask)
                    val a = if (aMask != 0) extractMasked(px, aMask) else 0xFF
                    out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                DecodedTexture(width, height, "DDS RGBA 32-bit", out)
            }
            else -> error("Unsupported DDS pixel format (flags=0x${pfFlags.toString(16)}, bpp=$rgbBits).")
        }
    }

    private fun extractMasked(px: Int, mask: Int): Int {
        if (mask == 0) return 0
        val shift = Integer.numberOfTrailingZeros(mask)
        val maxVal = (mask ushr shift) and 0xFF
        val v = (px and mask) ushr shift
        return if (maxVal == 255 || maxVal == 0) v and 0xFF else ((v * 255) / maxVal).coerceIn(0, 255)
    }

    private fun decodeDxt(data: ByteArray, startOffset: Int, width: Int, height: Int, variant: Int): IntArray {
        val out = IntArray(width * height)
        val blocksX = (width + 3) / 4
        val blocksY = (height + 3) / 4
        var pos = startOffset
        val colors = IntArray(4)

        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                val alphaBlockOff = if (variant == 3 || variant == 5) {
                    val o = pos
                    pos += 8
                    o
                } else -1

                require(pos + 8 <= data.size) { "DDS DXT$variant block truncated." }
                val c0 = u16le(data, pos)
                val c1 = u16le(data, pos + 2)
                val idxBits = i32le(data, pos + 4)
                pos += 8

                val r0 = ((c0 shr 11) and 0x1F) * 255 / 31
                val g0 = ((c0 shr 5) and 0x3F) * 255 / 63
                val b0 = (c0 and 0x1F) * 255 / 31
                val r1 = ((c1 shr 11) and 0x1F) * 255 / 31
                val g1 = ((c1 shr 5) and 0x3F) * 255 / 63
                val b1 = (c1 and 0x1F) * 255 / 31

                colors[0] = (0xFF shl 24) or (r0 shl 16) or (g0 shl 8) or b0
                colors[1] = (0xFF shl 24) or (r1 shl 16) or (g1 shl 8) or b1
                if (c0 > c1 || variant != 1) {
                    colors[2] = (0xFF shl 24) or (((2 * r0 + r1) / 3) shl 16) or (((2 * g0 + g1) / 3) shl 8) or ((2 * b0 + b1) / 3)
                    colors[3] = (0xFF shl 24) or (((r0 + 2 * r1) / 3) shl 16) or (((g0 + 2 * g1) / 3) shl 8) or ((b0 + 2 * b1) / 3)
                } else {
                    colors[2] = (0xFF shl 24) or (((r0 + r1) / 2) shl 16) or (((g0 + g1) / 2) shl 8) or ((b0 + b1) / 2)
                    colors[3] = 0x00000000
                }

                // BC3 (DXT5) alpha palette
                var a0 = 255
                var a1 = 255
                var alphaIdx = 0L
                if (variant == 5) {
                    a0 = u8(data, alphaBlockOff)
                    a1 = u8(data, alphaBlockOff + 1)
                    for (k in 0 until 6) alphaIdx = alphaIdx or ((u8(data, alphaBlockOff + 2 + k).toLong()) shl (8 * k))
                }

                for (py in 0 until 4) {
                    for (px in 0 until 4) {
                        val x = bx * 4 + px
                        val y = by * 4 + py
                        if (x >= width || y >= height) continue
                        val pIdx = py * 4 + px
                        val rgb = colors[(idxBits ushr (pIdx * 2)) and 0x3]
                        val alpha = when (variant) {
                            1 -> (rgb ushr 24) and 0xFF
                            3 -> {
                                val byteVal = u8(data, alphaBlockOff + pIdx / 2)
                                val nibble = if (pIdx % 2 == 0) byteVal and 0x0F else (byteVal ushr 4) and 0x0F
                                nibble * 17
                            }
                            else -> {
                                val ai = ((alphaIdx ushr (pIdx * 3)) and 0x7L).toInt()
                                when {
                                    ai == 0 -> a0
                                    ai == 1 -> a1
                                    a0 > a1 -> ((8 - ai) * a0 + (ai - 1) * a1) / 7
                                    ai < 6 -> ((6 - ai) * a0 + (ai - 1) * a1) / 5
                                    ai == 6 -> 0
                                    else -> 255
                                }
                            }
                        }
                        out[y * width + x] = (alpha shl 24) or (rgb and 0x00FFFFFF)
                    }
                }
            }
        }
        return out
    }

    private fun u8(d: ByteArray, o: Int): Int = d[o].toInt() and 0xFF
    private fun u16le(d: ByteArray, o: Int): Int = u8(d, o) or (u8(d, o + 1) shl 8)
    private fun i32le(d: ByteArray, o: Int): Int =
        u8(d, o) or (u8(d, o + 1) shl 8) or (u8(d, o + 2) shl 16) or (u8(d, o + 3) shl 24)
}
