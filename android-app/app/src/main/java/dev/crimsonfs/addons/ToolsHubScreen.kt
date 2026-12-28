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
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Storage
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
 * Modular Toolbox hub. Heavy add-on screens are lazy-instantiated only when tapped,
 * keeping `FilesScreen` startup and scroll performance untouched.
 */
@Composable
fun ToolsHubScreen(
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
                "Tap any file's ⋮ menu in Files to open these tools directly on that item.",
                color = palette.muted,
                fontSize = 12.5.sp,
            )
        }
        item {
            ToolCard(
                icon = Icons.Outlined.Extension,
                title = "Bedrock Pack Studio",
                desc = "Validate manifest.json, spot duplicate UUIDs & missing scripts, regenerate UUIDv4s, and repack .mcpack / .mcaddon.",
                onClick = { onOpenBatchInfo("Long-press or tap ⋮ on any .mcpack, .mcaddon, or pack folder → Pack Studio.") },
            )
        }
        item {
            ToolCard(
                icon = Icons.Outlined.Fingerprint,
                title = "Checksums (CRC32 / MD5 / SHA-1 / SHA-256)",
                desc = "Streamed 256 KiB hashing with clipboard paste-to-compare.",
                onClick = { onOpenBatchInfo("Tap ⋮ on any file → Checksums.") },
            )
        }
        item {
            ToolCard(
                icon = Icons.Outlined.Android,
                title = "APK / XAPK Inspector",
                desc = "Inspect package ID, versionCode, SDK levels, ABIs, permissions, and SHA-256 signing cert digest.",
                onClick = { onOpenBatchInfo("Tap ⋮ on any .apk / .xapk / .apkm → Inspect APK.") },
            )
        }
        item {
            ToolCard(
                icon = Icons.Outlined.Storage,
                title = "SQLite Viewer (Read-Only)",
                desc = "Safely inspects a cache copy: table browser, schema, pagination, and filter.",
                onClick = { onOpenBatchInfo("Tap ⋮ on any .db / .sqlite file → SQLite Viewer.") },
            )
        }
        item {
            ToolCard(
                icon = Icons.Outlined.Code,
                title = "Hex Viewer",
                desc = "Random-access 4–16 KiB windows via RandomAccessFile. Flat RAM on 100 GB files.",
                onClick = { onOpenBatchInfo("Tap ⋮ on any file → Hex Viewer.") },
            )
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
