package dev.crimsonfs.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.R
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.core.ExternalHandoff
import dev.crimsonfs.core.FileKind
import dev.crimsonfs.core.MinecraftImportResult
import dev.crimsonfs.core.MinecraftImporter
import dev.crimsonfs.service.ArchiveTransferService
import dev.crimsonfs.storage.StandardStorageProvider
import dev.crimsonfs.storage.StorageGuards
import dev.crimsonfs.storage.StorageItem
import dev.crimsonfs.storage.StorageResult
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    currentDir: String,
    onNavigate: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenArchive: (String) -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenThemes: () -> Unit,
    onEditTextFile: (File) -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val storage = remember { StandardStorageProvider() }

    var searchQuery by remember { mutableStateOf("") }
    var bentoMode by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<StorageItem>>(emptyList()) }
    var errorNotice by remember { mutableStateOf<String?>(null) }
    var activeItem by remember { mutableStateOf<StorageItem?>(null) }

    val spaceInfo = remember(currentDir) {
        runCatching { StorageGuards.querySpace(currentDir) }.getOrNull()
    }

    LaunchedEffect(currentDir) {
        when (val res = storage.list(currentDir)) {
            is StorageResult.Ok -> {
                items = res.value
                errorNotice = null
            }
            is StorageResult.UnsupportedAccess -> {
                items = emptyList()
                errorNotice = res.reason
            }
            is StorageResult.PermissionDenied -> {
                items = emptyList()
                errorNotice = res.reason
            }
            is StorageResult.Failed -> {
                items = emptyList()
                errorNotice = res.message
            }
        }
    }

    val filtered = remember(items, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) items else items.filter { it.name.contains(q, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        // Simple calm header
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Outlined.Menu, contentDescription = "Menu", tint = palette.text)
            }
            Image(
                painter = painterResource(R.drawable.ic_splash_logo),
                contentDescription = "CrimsonFS",
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("CrimsonFS", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                val freeText = spaceInfo?.let {
                    "${formatBytes(it.availableBytes)} free of ${formatBytes(it.totalBytes)}"
                } ?: "Shared storage"
                Text(freeText, color = palette.muted, fontSize = 12.sp)
            }
            IconButton(onClick = onOpenThemes) {
                Icon(Icons.Outlined.Palette, contentDescription = "Themes", tint = palette.text)
            }
        }

        // Clean search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search files and folders", color = palette.muted, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = palette.muted) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = palette.surface,
                unfocusedContainerColor = palette.surface,
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.border,
                focusedTextColor = palette.text,
                unfocusedTextColor = palette.text,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )

        // Breadcrumb row
        val parts = remember(currentDir) { currentDir.split('/').filter { it.isNotEmpty() } }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                Text(
                    "Storage",
                    color = palette.muted,
                    fontSize = 12.5.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                        onNavigate(File(currentDir).parent ?: currentDir)
                    }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            items(parts.size) { idx ->
                val target = "/" + parts.take(idx + 1).joinToString("/")
                val isLast = idx == parts.lastIndex
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("›", color = palette.muted, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        parts[idx],
                        color = if (isLast) palette.text else palette.muted,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 12.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isLast) palette.surface else Color.Transparent)
                            .clickable { onNavigate(target) }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Storage strip
        if (spaceInfo != null && spaceInfo.totalBytes > 0L) {
            val usedFrac = ((spaceInfo.totalBytes - spaceInfo.availableBytes).toFloat() / spaceInfo.totalBytes.toFloat()).coerceIn(0f, 1f)
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Internal Storage", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text("${formatBytes(spaceInfo.totalBytes - spaceInfo.availableBytes)} used", color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { usedFrac },
                        color = palette.accent,
                        trackColor = palette.surfaceRaised,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
                    )
                }
            }
        }

        // Section head + List / Bento toggle
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("${filtered.size} items", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.surface)
                    .padding(2.dp),
            ) {
                listOf("List" to false, "Bento" to true).forEach { (label, isBento) ->
                    val active = bentoMode == isBento
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) palette.surfaceRaised else Color.Transparent)
                            .clickable { bentoMode = isBento }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(label, color = if (active) palette.text else palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Error / OS restriction banner
        errorNotice?.let { notice ->
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.warning),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(notice, color = palette.text, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
            }
        }

        if (bentoMode) {
            // Bounded 2-column Bento layout: guaranteed zero horizontal overflow.
            val bentoRows = remember(filtered) { buildBentoRows(filtered) }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(bentoRows) { rowItems ->
                    if (rowItems.size == 1) {
                        BentoTile(
                            item = rowItems[0],
                            wide = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { if (rowItems[0].isDirectory) onNavigate(rowItems[0].path) else activeItem = rowItems[0] },
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { item ->
                                BentoTile(
                                    item = item,
                                    wide = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { if (item.isDirectory) onNavigate(item.path) else activeItem = item },
                                )
                            }
                            if (rowItems.size < 2) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filtered, key = { it.path }) { item ->
                    FileRow(
                        item = item,
                        onClick = { if (item.isDirectory) onNavigate(item.path) else activeItem = item },
                    )
                }
            }
        }
    }

    // Strict classifier-driven action sheet
    activeItem?.let { item ->
        val kind = remember(item.name) { CrimsonNative.classify(item.name) }
        ModalBottomSheet(
            onDismissRequest = { activeItem = null },
            containerColor = palette.surface,
            contentColor = palette.text,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(item.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val subtitle = when {
                    kind == FileKind.ZIP_ARCHIVE -> "ZIP archive · ${formatBytes(item.sizeBytes)}"
                    kind.isMinecraftDirect -> "Minecraft file · ${formatBytes(item.sizeBytes)}"
                    kind == FileKind.OTHER_ARCHIVE -> "Archive · ${formatBytes(item.sizeBytes)}"
                    else -> formatBytes(item.sizeBytes)
                }
                Text(subtitle, color = palette.muted, fontSize = 12.5.sp)
                Spacer(Modifier.height(14.dp))

                if (kind.isMinecraftDirect) {
                    // Explicit .mcpack / .mcaddon / .mcworld / .mctemplate ONLY (never .zip!)
                    SheetPrimaryButton("Install to Minecraft") {
                        activeItem = null
                        when (val res = MinecraftImporter.importToMinecraft(context, File(item.path))) {
                            MinecraftImportResult.Launched -> onMessage("Opening in Minecraft…")
                            is MinecraftImportResult.Error -> onMessage(res.message)
                        }
                    }
                    SheetOption("Browse contents") {
                        activeItem = null
                        onOpenArchive(item.path)
                    }
                } else if (kind == FileKind.ZIP_ARCHIVE || kind == FileKind.OTHER_ARCHIVE) {
                    // Strict rule: `.zip` ALWAYS opens as a normal ZIP archive (even `.mcpack.zip`)
                    SheetPrimaryButton("Open archive") {
                        activeItem = null
                        onOpenArchive(item.path)
                    }
                    SheetOption("Extract here") {
                        activeItem = null
                        val dest = File(item.path).parent ?: currentDir
                        ArchiveTransferService.enqueueExtract(context, item.path, dest, ConflictPolicy.OVERWRITE)
                        onOpenTransfers()
                    }
                } else {
                    val lower = item.name.lowercase()
                    if (lower.endsWith(".txt") || lower.endsWith(".json") || lower.endsWith(".cfg") || lower.endsWith(".ini") || lower.endsWith(".lua")) {
                        SheetPrimaryButton("View / edit text") {
                            activeItem = null
                            onEditTextFile(File(item.path))
                        }
                    }
                    SheetOption("Open with…") {
                        activeItem = null
                        ExternalHandoff.openWith(context, File(item.path)).onFailure {
                            onMessage(it.message ?: "No app available to open this file.")
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

private fun buildBentoRows(items: List<StorageItem>): List<List<StorageItem>> {
    val rows = mutableListOf<List<StorageItem>>()
    var i = 0
    while (i < items.size) {
        val cur = items[i]
        val isWide = cur.sizeBytes >= 1_073_741_824L || (i % 5 == 0 && !cur.isDirectory)
        if (isWide) {
            rows += listOf(cur)
            i++
        } else if (i + 1 < items.size) {
            rows += listOf(cur, items[i + 1])
            i += 2
        } else {
            rows += listOf(cur)
            i++
        }
    }
    return rows
}

@Composable
private fun BentoTile(
    item: StorageItem,
    wide: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val kind = remember(item.name, item.isDirectory) {
        if (item.isDirectory) null else CrimsonNative.classify(item.name)
    }
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        if (wide) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryBadgeIcon(item.isDirectory, kind, item.name)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (item.isDirectory) "Folder" else formatBytes(item.sizeBytes), color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
            }
        } else {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryBadgeIcon(item.isDirectory, kind, item.name)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(item.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (item.isDirectory) "Folder" else formatBytes(item.sizeBytes), color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun FileRow(item: StorageItem, onClick: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    val kind = remember(item.name, item.isDirectory) {
        if (item.isDirectory) null else CrimsonNative.classify(item.name)
    }
    Surface(
        color = palette.surface,
        border = BorderStroke(0.5.dp, palette.border),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryBadgeIcon(item.isDirectory, kind, item.name)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, color = palette.text, fontWeight = FontWeight.Medium, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (item.isDirectory) "Folder" else formatBytes(item.sizeBytes),
                    color = palette.muted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text("›", color = palette.muted, fontSize = 18.sp)
        }
    }
}

@Composable
private fun CategoryBadgeIcon(isDir: Boolean, kind: FileKind?, name: String) {
    val palette = LocalCrimsonPalette.current
    val (icon, tint) = when {
        isDir -> Icons.Outlined.Folder to palette.accent
        kind == FileKind.ZIP_ARCHIVE || kind == FileKind.OTHER_ARCHIVE -> Icons.Outlined.Archive to palette.accent
        kind?.isMinecraftDirect == true -> Icons.Outlined.Extension to palette.success
        name.endsWith(".apk", true) || name.endsWith(".xapk", true) -> Icons.Outlined.Android to palette.warning
        else -> Icons.Outlined.Description to palette.muted
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SheetPrimaryButton(label: String, onClick: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = palette.accent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
            Text(label, color = palette.onAccent, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SheetOption(label: String, onClick: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = palette.text, fontSize = 14.5.sp, modifier = Modifier.fillMaxWidth())
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
