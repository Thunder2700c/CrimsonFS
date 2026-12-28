package dev.crimsonfs.addons

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

/**
 * Modular Toolbox hub. Heavy add-on screens are lazy-instantiated only when opened,
 * keeping `FilesScreen` startup and scroll performance untouched.
 */
@Composable
fun ToolsHubScreen(
    onOpenVault: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenDuplicateFinder: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSecurityLock: () -> Unit,
    onOpenWifiServer: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenBatchInfo: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().background(palette.bg),
    ) {
        item {
            Text("Toolbox", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(
                "All utilities run lazily on demand — zero bloat on Files startup.",
                color = palette.muted,
                fontSize = 12.5.sp,
            )
        }
        item { Text("Backup, Storage & Network", color = palette.muted, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        item {
            ToolCard(Icons.Outlined.History, "Game Save & Mod Snapshot Vault", "Pin save folders, take tar.zst snapshots with SHA-256, and rollback safely.", onOpenVault)
        }
        item {
            ToolCard(Icons.Outlined.PieChart, "Storage Analyzer", "Category breakdown, top folders, and largest 25 files scanned off main thread.", onOpenStorageAnalyzer)
        }
        item {
            ToolCard(Icons.Outlined.FileCopy, "Exact Duplicate Finder", "Groups by exact byte size, hashes SHA-256 only on collisions, keeps 1 copy safe.", onOpenDuplicateFinder)
        }
        item {
            ToolCard(Icons.Outlined.DeleteOutline, "Recycle Bin (Optional Trash)", "Toggle .crimsonfs_trash for deleted items, restore, or Empty Trash.", onOpenTrash)
        }
        item {
            ToolCard(Icons.Outlined.Lock, "Biometric / PIN Folder Lock", "Gate app launch or pinned folders inside CrimsonFS via device biometric/PIN.", onOpenSecurityLock)
        }
        item {
            ToolCard(Icons.Outlined.Wifi, "Local Wi-Fi HTTP Server", "Opt-in LAN-only file browser with random 6-digit PIN and Stop notification.", onOpenWifiServer)
        }

        item { Text("File-Context Tools (via ⋮ in Files)", color = palette.muted, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        item {
            ToolCard(Icons.Outlined.Extension, "Bedrock Pack Studio", "Validate manifest.json, spot duplicate UUIDs, regenerate UUIDv4s & repack .mcpack/.mcaddon.") {
                onOpenBatchInfo("Tap ⋮ on any .mcpack, .mcaddon, or pack folder → Pack Studio.")
            }
        }
        item {
            ToolCard(Icons.Outlined.AudioFile, "Audio Tag Editor", "Edit title, artist, album, year, track, genre & cover art (.mp3/.flac/.ogg/.m4a).") {
                onOpenBatchInfo("Tap ⋮ on any .mp3, .flac, .ogg, or .m4a → Edit audio tags.")
            }
        }
        item {
            ToolCard(Icons.Outlined.Image, "Game Texture Previewer (TGA / DDS)", "Decode uncompressed/RLE TGA and RGBA/BC1/BC2/BC3 DDS with PNG export.") {
                onOpenBatchInfo("Tap ⋮ on any .tga or .dds texture → Preview texture.")
            }
        }
        item {
            ToolCard(Icons.Outlined.Fingerprint, "Checksums (CRC32 / MD5 / SHA-1 / SHA-256)", "Streamed 256 KiB hashing with clipboard compare.") {
                onOpenBatchInfo("Tap ⋮ on any file → Checksums.")
            }
        }
        item {
            ToolCard(Icons.Outlined.Android, "APK / XAPK Inspector", "Inspect package ID, versionCode, SDKs, ABIs, permissions & signing cert SHA-256.") {
                onOpenBatchInfo("Tap ⋮ on any .apk / .xapk / .apkm → Inspect APK.")
            }
        }
        item {
            ToolCard(Icons.Outlined.Storage, "SQLite Viewer (Read-Only)", "Browse tables, schema & paginated rows from a safe cache copy.") {
                onOpenBatchInfo("Tap ⋮ on any .db / .sqlite file → SQLite Viewer.")
            }
        }
        item {
            ToolCard(Icons.Outlined.Code, "Hex Viewer", "Random-access 4–16 KiB windows — flat RAM on 100 GB files.") {
                onOpenBatchInfo("Tap ⋮ on any file → Hex Viewer.")
            }
        }

        item { Text("About", color = palette.muted, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        item {
            ToolCard(Icons.Outlined.Info, "About & Open-Source Licenses", "MIT, BSD, Apache-2.0 & LGPL-2.1+ (jaudiotagger) notices and source links.", onOpenLicenses)
        }
    }
}

@Composable
private fun ToolCard(
    icon: ImageVector,
    title: String,
    desc: String,
    onClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(desc, color = palette.muted, fontSize = 12.sp, lineHeight = 16.5.sp)
            }
        }
    }
}
