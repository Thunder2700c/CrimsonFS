package dev.crimsonfs.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CrimsonCoreLogicTest {
    @Before
    fun resetClipboard() {
        FileClipboard.clear()
    }

    @Test
    fun `splitStemAndExt preserves double extensions and dotfiles`() {
        assertEquals(StemAndExt("addon.mcpack", ".zip"), FileOps.splitStemAndExt("addon.mcpack.zip"))
        assertEquals(StemAndExt("21. Overdrive", ".mp3"), FileOps.splitStemAndExt("21. Overdrive.mp3"))
        assertEquals(StemAndExt("pack", ".mcpack"), FileOps.splitStemAndExt("pack.mcpack"))
        assertEquals(StemAndExt(".gitignore", ""), FileOps.splitStemAndExt(".gitignore"))
        assertEquals(StemAndExt("README", ""), FileOps.splitStemAndExt("README"))
    }

    @Test
    fun `isSameOrDescendant blocks self and nested targets but allows sibling prefixes`() {
        assertTrue(FileOps.isSameOrDescendant("/storage/emulated/0/Download", "/storage/emulated/0/Download"))
        assertTrue(FileOps.isSameOrDescendant("/storage/emulated/0/Download", "/storage/emulated/0/Download/sub"))
        assertTrue(FileOps.isSameOrDescendant("/storage/emulated/0/Download/", "/storage/emulated/0/Download/a/b/c"))
        assertFalse(FileOps.isSameOrDescendant("/storage/emulated/0/Download", "/storage/emulated/0/Download2"))
        assertFalse(FileOps.isSameOrDescendant("/storage/emulated/0/Download", "/storage/emulated/0/Documents"))
    }

    @Test
    fun `autoNumberedName preserves final extension`() {
        val taken = setOf("addon.mcpack.zip", "addon.mcpack (1).zip", "notes", "notes (1)")
        assertEquals("addon.mcpack (2).zip", FileOps.autoNumberedName("addon.mcpack.zip") { it in taken })
        assertEquals("notes (2)", FileOps.autoNumberedName("notes") { it in taken })
        assertEquals("fresh.mp3", FileOps.autoNumberedName("fresh.mp3") { it in taken })
    }

    @Test
    fun `FileClipboard tracks copy cut remove and clear`() {
        assertNull(FileClipboard.state.value)
        val a = ClipboardEntry("/a.mp3", "a.mp3", false, 1024L)
        val b = ClipboardEntry("/b.zip", "b.zip", false, 2048L)

        FileClipboard.setCopy(listOf(a, b, a), "Standard")
        assertEquals(ClipboardOp.COPY, FileClipboard.state.value?.op)
        assertEquals(2, FileClipboard.state.value?.count)
        assertEquals(3072L, FileClipboard.state.value?.totalBytes)
        assertEquals("Paste Here", FileClipboard.state.value?.pasteLabel)

        FileClipboard.setCut(listOf(a, b), "Standard")
        assertEquals(ClipboardOp.CUT, FileClipboard.state.value?.op)
        assertEquals("Move Here", FileClipboard.state.value?.pasteLabel)

        FileClipboard.removeItem("/a.mp3")
        assertEquals(1, FileClipboard.state.value?.count)
        FileClipboard.removeItem("/b.zip")
        assertNull(FileClipboard.state.value)
    }

    @Test
    fun `buildBreadcrumbs collapses internal root cleanly`() {
        val root = "/storage/emulated/0"
        assertEquals(
            listOf("Internal Storage" to "/storage/emulated/0"),
            FileOps.buildBreadcrumbs("/storage/emulated/0", root),
        )
        assertEquals(
            listOf(
                "Internal Storage" to "/storage/emulated/0",
                "Download" to "/storage/emulated/0/Download",
                "Mods" to "/storage/emulated/0/Download/Mods",
            ),
            FileOps.buildBreadcrumbs("/storage/emulated/0/Download/Mods", root),
        )
    }

    @Test
    fun `MinecraftImporter intent spec strictly excludes zip files`() {
        val mc = MinecraftImporter.buildIntentSpec("shaders.mcpack", FileKind.MINECRAFT_PACK)
        assertNotNull(mc)
        assertEquals("com.mojang.minecraftpe", mc!!.targetPackage)
        assertEquals("application/octet-stream", mc.mimeType)

        assertNotNull(MinecraftImporter.buildIntentSpec("bundle.mcaddon", FileKind.MINECRAFT_ADDON))
        assertNotNull(MinecraftImporter.buildIntentSpec("world.mcworld", FileKind.MINECRAFT_WORLD))
        assertNotNull(MinecraftImporter.buildIntentSpec("tpl.mctemplate", FileKind.MINECRAFT_TEMPLATE))

        assertNull(MinecraftImporter.buildIntentSpec("addon.mcpack.zip", FileKind.ZIP_ARCHIVE))
        assertNull(MinecraftImporter.buildIntentSpec("addon.mcpack.zip", FileKind.MINECRAFT_PACK))
        assertNull(MinecraftImporter.buildIntentSpec("normal.zip", FileKind.ZIP_ARCHIVE))
        assertNull(MinecraftImporter.buildIntentSpec("song.mp3", FileKind.REGULAR_FILE))
    }

    @Test
    fun `isLikelyTextBytes detects arbitrary text files and rejects binary`() {
        val customConfig = "host=127.0.0.1\nport=19132\n# comment\n".encodeToByteArray()
        assertTrue(FileOps.isLikelyTextBytes(customConfig))
        assertTrue(FileOps.isLikelyTextBytes(ByteArray(0)))

        val mp3Header = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00)
        assertFalse(FileOps.isLikelyTextBytes(mp3Header))
    }

    @Test
    fun `parentDirOf steps up cleanly and stops at internal root`() {
        val root = "/storage/emulated/0"
        assertEquals("/storage/emulated/0/Download", FileOps.parentDirOf("/storage/emulated/0/Download/Mods", root))
        assertEquals("/storage/emulated/0", FileOps.parentDirOf("/storage/emulated/0/Download", root))
        assertNull(FileOps.parentDirOf("/storage/emulated/0", root))
        assertNull(FileOps.parentDirOf("/storage/emulated/0/", root))
    }

    @Test
    fun `buildArchiveFolderView and parentArchivePrefix handle nested folders`() {
        val entries = listOf(
            ArchiveEntry("manifest.json", 512L, isDir = false, isSymlink = false),
            ArchiveEntry("textures/", 0L, isDir = true, isSymlink = false),
            ArchiveEntry("textures/blocks/stone.png", 1024L, isDir = false, isSymlink = false),
            ArchiveEntry("textures/blocks/dirt.png", 2048L, isDir = false, isSymlink = false),
            ArchiveEntry("textures/items/sword.png", 256L, isDir = false, isSymlink = false),
        )
        val rootRows = FileOps.buildArchiveFolderView(entries, "")
        assertEquals(2, rootRows.size)
        assertTrue(rootRows[0].isDir)
        assertEquals("textures", rootRows[0].name)
        assertEquals("textures/", rootRows[0].fullPath)
        assertEquals(3, rootRows[0].childCount)
        assertEquals(3328L, rootRows[0].sizeBytes)
        assertEquals("manifest.json", rootRows[1].name)

        val texRows = FileOps.buildArchiveFolderView(entries, "textures/")
        assertEquals(listOf("blocks", "items"), texRows.map { it.name })
        assertEquals(2, texRows[0].childCount)
        assertEquals(3072L, texRows[0].sizeBytes)

        assertEquals("textures/", FileOps.parentArchivePrefix("textures/blocks/"))
        assertEquals("", FileOps.parentArchivePrefix("textures/"))
        assertEquals("", FileOps.parentArchivePrefix(""))
    }

    @Test
    fun `formatBytes formats terabytes accurately`() {
        assertEquals("2.00 TB", FileOps.formatBytes(2L * 1_099_511_627_776L))
        assertEquals("5.0 GB", FileOps.formatBytes(5L * 1_073_741_824L))
    }

    @Test
    fun `shouldSkipPreScan skips only large sequential compressed streams`() {
        val over = FileOps.PRE_SCAN_SKIP_THRESHOLD_BYTES + 1L
        val under = FileOps.PRE_SCAN_SKIP_THRESHOLD_BYTES
        assertTrue(FileOps.shouldSkipPreScan("/sdcard/Download/backup.tar.gz", over))
        assertTrue(FileOps.shouldSkipPreScan("/sdcard/Download/game.tar.xz", over))
        assertTrue(FileOps.shouldSkipPreScan("/sdcard/Download/dump.tar.zst", over))
        assertFalse(FileOps.shouldSkipPreScan("/sdcard/Download/small.tar.gz", under))
        assertFalse(FileOps.shouldSkipPreScan("/sdcard/Download/huge_game.zip", over))
        assertFalse(FileOps.shouldSkipPreScan("/sdcard/Download/huge.tar", over))
    }

    @Test
    fun `formatDuration formats mm ss and h mm ss`() {
        assertEquals("00:00", FileOps.formatDuration(0L))
        assertEquals("01:25", FileOps.formatDuration(85L))
        assertEquals("1:02:03", FileOps.formatDuration(3723L))
    }
}
