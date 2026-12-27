package dev.crimsonfs.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.R
import dev.crimsonfs.core.ClipboardEntry
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.DirectoryLoader
import dev.crimsonfs.core.ExternalHandoff
import dev.crimsonfs.core.FileCategory
import dev.crimsonfs.core.FileClipboard
import dev.crimsonfs.core.FileKind
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.MinecraftImportResult
import dev.crimsonfs.core.MinecraftImporter
import dev.crimsonfs.core.OutputFormat
import dev.crimsonfs.core.ShareHelper
import dev.crimsonfs.core.TransferManager
import dev.crimsonfs.storage.StandardStorageProvider
import dev.crimsonfs.storage.StorageResult
import dev.crimsonfs.ui.model.FileUiItem
import dev.crimsonfs.ui.model.StorageSummaryUi
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface FilesDialog {
    data class Rename(val item: FileUiItem) : FilesDialog
    data class Delete(val items: List<FileUiItem>) : FilesDialog
    data class Compress(val items: List<FileUiItem>) : FilesDialog
    data class Properties(val items: List<FileUiItem>) : FilesDialog
    data object NewFolder : FilesDialog
    data object NewFile : FilesDialog
    data object ClipboardViewer : FilesDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    currentDir: String,
    internalRoot: String,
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
    val scope = rememberCoroutineScope()
    val storage = remember { StandardStorageProvider() }

    val clipboard by FileClipboard.state.collectAsState()
    val conflictPrompt by TransferManager.conflictPrompt.collectAsState()
    val refreshTick by TransferManager.refreshSignal.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var bentoMode by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<FileUiItem>>(emptyList()) }
    var filtered by remember { mutableStateOf<List<FileUiItem>>(emptyList()) }
    var spaceSummary by remember { mutableStateOf<StorageSummaryUi?>(null) }
    var errorNotice by remember { mutableStateOf<String?>(null) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeSheetItem by remember { mutableStateOf<FileUiItem?>(null) }
    var activeDialog by remember { mutableStateOf<FilesDialog?>(null) }
    var fabExpanded by remember { mutableStateOf(false) }
    var batchMoreOpen by remember { mutableStateOf(false) }

    val isAtRoot by remember(currentDir, internalRoot) {
        derivedStateOf { FileOps.normalizePosix(currentDir) == FileOps.normalizePosix(internalRoot) }
    }
    val inSelectionMode by remember { derivedStateOf { selectedPaths.isNotEmpty() } }
    val selectedItems by remember(items) {
        derivedStateOf { items.filter { it.path in selectedPaths } }
    }
    val selectedBytes by remember(selectedItems) {
        derivedStateOf { selectedItems.sumOf { it.sizeBytes } }
    }
    val breadcrumbs = remember(currentDir, internalRoot) {
        FileOps.buildBreadcrumbs(currentDir, internalRoot)
    }

    // Clear selection when changing directory.
    LaunchedEffect(currentDir) {
        selectedPaths = emptySet()
    }

    // Strict off-main-thread directory load, StatFs caching, classification, and formatting.
    LaunchedEffect(currentDir, refreshTick) {
        val snap = DirectoryLoader.load(storage, currentDir)
        items = snap.items
        spaceSummary = snap.storageSummary
        errorNotice = snap.errorMessage
    }

    // Filter off the UI thread.
    LaunchedEffect(items, searchQuery) {
        val q = searchQuery.trim()
        filtered = if (q.isEmpty()) {
            items
        } else {
            withContext(Dispatchers.Default) {
                items.filter { it.name.contains(q, ignoreCase = true) }
            }
        }
    }

    val toggleSelect: (String) -> Unit = remember {
        { path: String ->
            selectedPaths = if (path in selectedPaths) selectedPaths - path else selectedPaths + path
        }
    }

    val openItem: (FileUiItem) -> Unit = remember(onNavigate, onOpenArchive, onEditTextFile, onMessage, context, scope) {
        { item: FileUiItem ->
            when {
                item.isDirectory -> onNavigate(item.path)
                item.kind.isMinecraftDirect -> {
                    when (val res = MinecraftImporter.importToMinecraft(context, File(item.path))) {
                        MinecraftImportResult.Launched -> onMessage("Opening in Minecraft…")
                        is MinecraftImportResult.Error -> onMessage(res.message)
                    }
                }
                item.kind == FileKind.ZIP_ARCHIVE || item.kind == FileKind.OTHER_ARCHIVE -> {
                    // Strict rule: `.zip` ALWAYS opens as a ZIP archive (even `.mcpack.zip`).
                    onOpenArchive(item.path)
                }
                FileOps.isEditableText(item.name) -> onEditTextFile(File(item.path))
                else -> {
                    val file = File(item.path)
                    scope.launch {
                        val isText = withContext(Dispatchers.IO) {
                            file.length() <= 2L * 1024L * 1024L && FileOps.isLikelyTextFile(file)
                        }
                        if (isText) {
                            onEditTextFile(file)
                        } else {
                            ExternalHandoff.openWith(context, file).onFailure {
                                onMessage(it.message ?: "No app available to open this file.")
                            }
                        }
                    }
                }
            }
            Unit
        }
    }

    val toClipboardEntries: (List<FileUiItem>) -> List<ClipboardEntry> = { list ->
        list.map { ClipboardEntry(it.path, it.name, it.isDirectory, it.sizeBytes) }
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (inSelectionMode) {
                // Contextual multi-select top bar
                Surface(color = palette.surface, border = BorderStroke(0.5.dp, palette.border)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { selectedPaths = emptySet() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close selection", tint = palette.text)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${selectedItems.size} selected",
                                color = palette.text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                            )
                            Text(
                                FileOps.formatBytes(selectedBytes),
                                color = palette.muted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        IconButton(onClick = { selectedPaths = filtered.map { it.path }.toSet() }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all", tint = palette.text)
                        }
                        TextButton(onClick = {
                            val all = filtered.map { it.path }.toSet()
                            selectedPaths = all - selectedPaths
                        }) {
                            Text("Invert", color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { selectedPaths = emptySet() }) {
                            Text("None", color = palette.muted, fontSize = 12.5.sp)
                        }
                    }
                }
            } else {
                // Clean header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Outlined.Menu, contentDescription = "Menu", tint = palette.text)
                    }
                    Image(
                        painter = painterResource(R.drawable.ic_splash_logo),
                        contentDescription = "CrimsonFS",
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("CrimsonFS", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.5.sp)
                        Text(
                            spaceSummary?.headerFreeText ?: "Shared storage",
                            color = palette.muted,
                            fontSize = 11.5.sp,
                        )
                    }
                    IconButton(onClick = onOpenThemes) {
                        Icon(Icons.Outlined.Palette, contentDescription = "Themes", tint = palette.text)
                    }
                }

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files and folders", color = palette.muted, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = palette.muted) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = palette.muted)
                            }
                        }
                    },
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }

            // Clean breadcrumbs (shows `Internal Storage › Download`, never `/storage/emulated/0`)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(breadcrumbs) { idx, (label, path) ->
                    val isLast = idx == breadcrumbs.lastIndex
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (idx > 0) {
                            Text("›", color = palette.muted, fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            label,
                            color = if (isLast) palette.text else palette.muted,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.5.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isLast) palette.surface else Color.Transparent)
                                .clickable { onNavigate(path) }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Hide usage card inside subfolders so more file rows fit cleanly.
            val summary = spaceSummary
            if (isAtRoot && !inSelectionMode && summary != null && summary.totalBytes > 0L) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Internal Storage", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(summary.usedText, color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.height(7.dp))
                        LinearProgressIndicator(
                            progress = { summary.usedFraction },
                            color = palette.accent,
                            trackColor = palette.surfaceRaised,
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                        )
                    }
                }
            }

            // Count + List/Bento toggle
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("${filtered.size} items", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(palette.surface).padding(2.dp),
                ) {
                    listOf("List" to false, "Bento" to true).forEach { (label, isBento) ->
                        val active = bentoMode == isBento
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) palette.surfaceRaised else Color.Transparent)
                                .clickable { bentoMode = isBento }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(label, color = if (active) palette.text else palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            errorNotice?.let { notice ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.warning),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(notice, color = palette.text, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
            }

            val bottomPad = when {
                inSelectionMode -> 76.dp
                clipboard != null -> 132.dp
                else -> 88.dp
            }

            if (bentoMode) {
                val bentoRows = remember(filtered) { buildBentoRows(filtered) }
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        items = bentoRows,
                        key = { "${it.first().path}|${it.getOrNull(1)?.path ?: ""}" },
                        contentType = { if (it.size == 1) 100 else 101 },
                    ) { rowItems ->
                        if (rowItems.size == 1) {
                            val item = rowItems[0]
                            val sel = item.path in selectedPaths
                            BentoTile(
                                item = item,
                                wide = true,
                                selected = sel,
                                selectionMode = inSelectionMode,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { if (inSelectionMode) toggleSelect(item.path) else openItem(item) },
                                onLongClick = { if (!inSelectionMode) toggleSelect(item.path) else activeSheetItem = item },
                                onBadgeClick = { toggleSelect(item.path) },
                                onMoreClick = { activeSheetItem = item },
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { item ->
                                    val sel = item.path in selectedPaths
                                    BentoTile(
                                        item = item,
                                        wide = false,
                                        selected = sel,
                                        selectionMode = inSelectionMode,
                                        modifier = Modifier.weight(1f),
                                        onClick = { if (inSelectionMode) toggleSelect(item.path) else openItem(item) },
                                        onLongClick = { if (!inSelectionMode) toggleSelect(item.path) else activeSheetItem = item },
                                        onBadgeClick = { toggleSelect(item.path) },
                                        onMoreClick = { activeSheetItem = item },
                                    )
                                }
                                if (rowItems.size < 2) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPad),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        items = filtered,
                        key = { it.path },
                        contentType = { it.contentType },
                    ) { item ->
                        val sel = item.path in selectedPaths
                        val rowClick: () -> Unit = remember(item, inSelectionMode) {
                            {
                                if (inSelectionMode) toggleSelect(item.path) else openItem(item)
                            }
                        }
                        val rowLongClick: () -> Unit = remember(item.path) {
                            { toggleSelect(item.path) }
                        }
                        val badgeClick: () -> Unit = remember(item.path) { { toggleSelect(item.path) } }
                        val moreClick: () -> Unit = remember(item) { { activeSheetItem = item } }
                        FileRow(
                            item = item,
                            selected = sel,
                            selectionMode = inSelectionMode,
                            onClick = rowClick,
                            onLongClick = rowLongClick,
                            onBadgeClick = badgeClick,
                            onMoreClick = moreClick,
                        )
                    }
                }
            }
        }

        // Multi-select batch bottom bar
        if (inSelectionMode) {
            Surface(
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BatchActionBtn(Icons.Outlined.ContentCopy, "Copy") {
                        FileClipboard.setCopy(toClipboardEntries(selectedItems), storage.backendName)
                        selectedPaths = emptySet()
                    }
                    BatchActionBtn(Icons.Outlined.ContentCut, "Cut") {
                        FileClipboard.setCut(toClipboardEntries(selectedItems), storage.backendName)
                        selectedPaths = emptySet()
                    }
                    BatchActionBtn(Icons.Outlined.Delete, "Delete") {
                        activeDialog = FilesDialog.Delete(selectedItems)
                    }
                    BatchActionBtn(Icons.Outlined.FolderZip, "Zip") {
                        activeDialog = FilesDialog.Compress(selectedItems)
                    }
                    BatchActionBtn(Icons.Outlined.Share, "Share") {
                        val files = selectedItems.map { File(it.path) }
                        ShareHelper.shareFiles(context, files).onFailure {
                            onMessage(it.message ?: "Could not share selected items.")
                        }
                    }
                    Box {
                        BatchActionBtn(Icons.Outlined.MoreVert, "More") { batchMoreOpen = true }
                        DropdownMenu(
                            expanded = batchMoreOpen,
                            onDismissRequest = { batchMoreOpen = false },
                        ) {
                            if (selectedItems.size == 1) {
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    onClick = {
                                        batchMoreOpen = false
                                        activeDialog = FilesDialog.Rename(selectedItems.first())
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Properties") },
                                onClick = {
                                    batchMoreOpen = false
                                    activeDialog = FilesDialog.Properties(selectedItems)
                                },
                            )
                        }
                    }
                }
            }
        } else {
            // Sticky clipboard Paste bar above bottom nav
            clipboard?.let { clip ->
                Surface(
                    color = palette.surfaceRaised,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.accent),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 80.dp, bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            clip.label,
                            color = palette.text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).clickable { activeDialog = FilesDialog.ClipboardViewer },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = {
                            val err = TransferManager.startPasteFromClipboard(context, currentDir)
                            if (err != null) onMessage(err) else onOpenTransfers()
                        }) {
                            Text(clip.pasteLabel, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { FileClipboard.clear() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear clipboard", tint = palette.muted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Create (+) FAB menu
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) {
                FloatingActionButton(
                    onClick = { fabExpanded = true },
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Create")
                }
                DropdownMenu(
                    expanded = fabExpanded,
                    onDismissRequest = { fabExpanded = false },
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                        text = { Text("New folder") },
                        onClick = { fabExpanded = false; activeDialog = FilesDialog.NewFolder },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.NoteAdd, contentDescription = null) },
                        text = { Text("New empty file") },
                        onClick = { fabExpanded = false; activeDialog = FilesDialog.NewFile },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.FolderZip, contentDescription = null) },
                        text = { Text("Create archive") },
                        onClick = {
                            fabExpanded = false
                            if (selectedItems.isNotEmpty()) {
                                activeDialog = FilesDialog.Compress(selectedItems)
                            } else {
                                onMessage("Select one or more items (tap icon badge or long-press), then tap Zip.")
                            }
                        },
                    )
                }
            }
        }
    }

    // Complete item action sheet
    activeSheetItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { activeSheetItem = null },
            containerColor = palette.surface,
            contentColor = palette.text,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryIconBadge(item.category, selected = false, onClick = {})
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.subtitleText, color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.height(10.dp))

                val openLabel = when {
                    item.isDirectory -> "Open folder"
                    item.kind.isMinecraftDirect -> "Install to Minecraft"
                    item.kind == FileKind.ZIP_ARCHIVE || item.kind == FileKind.OTHER_ARCHIVE -> "Open archive"
                    FileOps.isEditableText(item.name) -> "Open / edit text"
                    else -> "Open"
                }
                SheetActionRow(Icons.Outlined.OpenInNew, openLabel, highlight = true) {
                    activeSheetItem = null
                    openItem(item)
                }

                if (item.isArchiveBrowseable && item.kind.isMinecraftDirect) {
                    SheetActionRow(Icons.Outlined.Archive, "Browse as archive") {
                        activeSheetItem = null
                        onOpenArchive(item.path)
                    }
                } else if (item.kind == FileKind.ZIP_ARCHIVE || item.kind == FileKind.OTHER_ARCHIVE) {
                    SheetActionRow(Icons.Outlined.Archive, "Extract here") {
                        activeSheetItem = null
                        val dest = File(item.path).parent ?: currentDir
                        TransferManager.startExtract(context, item.path, dest, ConflictPolicy.OVERWRITE)
                        onOpenTransfers()
                    }
                }

                SheetActionRow(Icons.Outlined.SelectAll, "Select") {
                    activeSheetItem = null
                    selectedPaths = selectedPaths + item.path
                }
                SheetActionRow(Icons.Outlined.ContentCopy, "Copy") {
                    activeSheetItem = null
                    FileClipboard.setCopy(toClipboardEntries(listOf(item)), storage.backendName)
                    onMessage("Copied '${item.name}' to clipboard")
                }
                SheetActionRow(Icons.Outlined.ContentCut, "Cut (Move)") {
                    activeSheetItem = null
                    FileClipboard.setCut(toClipboardEntries(listOf(item)), storage.backendName)
                    onMessage("Cut '${item.name}' — navigate & tap Move Here")
                }
                SheetActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename") {
                    activeSheetItem = null
                    activeDialog = FilesDialog.Rename(item)
                }
                SheetActionRow(Icons.Outlined.Delete, "Delete") {
                    activeSheetItem = null
                    activeDialog = FilesDialog.Delete(listOf(item))
                }
                SheetActionRow(Icons.Outlined.FolderZip, "Compress") {
                    activeSheetItem = null
                    activeDialog = FilesDialog.Compress(listOf(item))
                }
                if (!item.isDirectory) {
                    SheetActionRow(Icons.Outlined.Code, "Open / edit as text") {
                        activeSheetItem = null
                        onEditTextFile(File(item.path))
                    }
                    SheetActionRow(Icons.Outlined.Share, "Share") {
                        activeSheetItem = null
                        ShareHelper.shareFiles(context, listOf(File(item.path))).onFailure {
                            onMessage(it.message ?: "Could not share file.")
                        }
                    }
                    SheetActionRow(Icons.Outlined.OpenInNew, "Open with…") {
                        activeSheetItem = null
                        ExternalHandoff.openWith(context, File(item.path)).onFailure {
                            onMessage(it.message ?: "No app available to open this file.")
                        }
                    }
                }
                SheetActionRow(Icons.Outlined.Info, "Properties") {
                    activeSheetItem = null
                    activeDialog = FilesDialog.Properties(listOf(item))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Dialogs (Rename, Delete, Compress, Properties, New Folder, New File, Clipboard Viewer)
    when (val dlg = activeDialog) {
        is FilesDialog.Rename -> {
            val split = remember(dlg.item.name, dlg.item.isDirectory) {
                if (dlg.item.isDirectory) FileOps.splitStemAndExt(dlg.item.name).copy(stem = dlg.item.name, ext = "")
                else FileOps.splitStemAndExt(dlg.item.name)
            }
            var tfv by remember(dlg.item.path) {
                mutableStateOf(TextFieldValue(dlg.item.name, selection = TextRange(0, split.stem.length)))
            }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("Rename", color = palette.text) },
                text = {
                    OutlinedTextField(
                        value = tfv,
                        onValueChange = { tfv = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val next = tfv.text.trim()
                        if (next.isEmpty() || next.contains('/')) {
                            onMessage("Enter a valid name.")
                            return@TextButton
                        }
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { storage.rename(dlg.item.path, next) }
                            when (res) {
                                is StorageResult.Ok -> {
                                    selectedPaths = emptySet()
                                    TransferManager.bumpRefresh()
                                    onMessage("Renamed to $next")
                                }
                                is StorageResult.Failed -> onMessage(res.message)
                                is StorageResult.PermissionDenied -> onMessage(res.reason)
                                is StorageResult.UnsupportedAccess -> onMessage(res.reason)
                            }
                            activeDialog = null
                        }
                    }) { Text("Rename", color = palette.accent) }
                },
                dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel", color = palette.muted) } },
            )
        }
        is FilesDialog.Delete -> {
            val label = if (dlg.items.size == 1) "'${dlg.items.first().name}'" else "${dlg.items.size} items"
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("Delete $label?", color = palette.text) },
                text = { Text("This permanently deletes the selected items from storage.", color = palette.muted) },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch {
                            var failCount = 0
                            withContext(Dispatchers.IO) {
                                dlg.items.forEach { it ->
                                    if (storage.delete(it.path) !is StorageResult.Ok) failCount++
                                }
                            }
                            selectedPaths = emptySet()
                            TransferManager.bumpRefresh()
                            onMessage(if (failCount == 0) "Deleted $label" else "Failed to delete $failCount item(s)")
                            activeDialog = null
                        }
                    }) { Text("Delete", color = palette.danger, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel", color = palette.muted) } },
            )
        }
        is FilesDialog.Compress -> {
            val defaultBase = if (dlg.items.size == 1) FileOps.splitStemAndExt(dlg.items.first().name).stem else "archive"
            var archiveBase by remember(dlg.items) { mutableStateOf(defaultBase) }
            var selectedFmt by remember(dlg.items) { mutableStateOf(OutputFormat.ZIP) }
            // Matches codecs compiled into Android arm64-v8a libarchive.so (zlib + lzma/xz).
            val choices = remember { listOf(OutputFormat.ZIP, OutputFormat.TAR, OutputFormat.TAR_GZ, OutputFormat.TAR_XZ) }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("Create archive", color = palette.text) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = archiveBase,
                            onValueChange = { archiveBase = it },
                            label = { Text("Archive name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        choices.forEach { fmt ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { selectedFmt = fmt },
                            ) {
                                RadioButton(selected = selectedFmt == fmt, onClick = { selectedFmt = fmt })
                                Text(fmt.label, color = palette.text, fontSize = 13.5.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val clean = archiveBase.trim().ifEmpty { "archive" }
                        val outPath = File(currentDir, "$clean${selectedFmt.extension}").absolutePath
                        TransferManager.startCreateArchive(
                            context,
                            outPath,
                            selectedFmt,
                            dlg.items.map { File(it.path) },
                        )
                        selectedPaths = emptySet()
                        activeDialog = null
                        onOpenTransfers()
                    }) { Text("Create", color = palette.accent, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel", color = palette.muted) } },
            )
        }
        is FilesDialog.Properties -> {
            val total = dlg.items.sumOf { it.sizeBytes }
            val body = if (dlg.items.size == 1) {
                val it = dlg.items.first()
                "Name: ${it.name}\nType: ${if (it.isDirectory) "Folder" else it.kind.name}\nSize: ${it.sizeText} (${it.sizeBytes} bytes)\nModified: ${it.dateText}\nWritable: ${if (it.canWrite) "Yes" else "No"}\nPath: ${it.path}"
            } else {
                "Selected: ${dlg.items.size} items\nTotal size: ${FileOps.formatBytes(total)} ($total bytes)\nFolder: $currentDir"
            }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("Properties", color = palette.text) },
                text = { Text(body, color = palette.muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                confirmButton = { TextButton(onClick = { activeDialog = null }) { Text("Close", color = palette.accent) } },
            )
        }
        FilesDialog.NewFolder -> {
            var name by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("New folder", color = palette.text) },
                text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Folder name") }) },
                confirmButton = {
                    TextButton(onClick = {
                        val clean = name.trim()
                        if (clean.isEmpty() || clean.contains('/')) return@TextButton
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { storage.mkdirs(File(currentDir, clean).absolutePath) }
                            TransferManager.bumpRefresh()
                            onMessage(if (res is StorageResult.Ok) "Created '$clean'" else "Could not create folder")
                            activeDialog = null
                        }
                    }) { Text("Create", color = palette.accent) }
                },
                dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel", color = palette.muted) } },
            )
        }
        FilesDialog.NewFile -> {
            var name by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text("New empty file", color = palette.text) },
                text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("notes.txt") }) },
                confirmButton = {
                    TextButton(onClick = {
                        val clean = name.trim()
                        if (clean.isEmpty() || clean.contains('/')) return@TextButton
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching { File(currentDir, clean).createNewFile() }.getOrDefault(false)
                            }
                            TransferManager.bumpRefresh()
                            onMessage(if (ok) "Created '$clean'" else "File already exists or permission denied")
                            activeDialog = null
                        }
                    }) { Text("Create", color = palette.accent) }
                },
                dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel", color = palette.muted) } },
            )
        }
        FilesDialog.ClipboardViewer -> {
            val clip = clipboard
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                containerColor = palette.surface,
                title = { Text(clip?.label ?: "Clipboard", color = palette.text) },
                text = {
                    Text(
                        clip?.items?.joinToString("\n") { "• ${it.name}" } ?: "Empty",
                        color = palette.muted,
                        fontSize = 12.5.sp,
                    )
                },
                confirmButton = { TextButton(onClick = { activeDialog = null }) { Text("Close", color = palette.accent) } },
                dismissButton = {
                    if (clip != null) {
                        TextButton(onClick = { FileClipboard.clear(); activeDialog = null }) {
                            Text("Clear", color = palette.danger)
                        }
                    }
                },
            )
        }
        null -> {}
    }

    // Interactive conflict resolution dialog
    conflictPrompt?.let { prompt ->
        var applyAll by remember(prompt) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { TransferManager.resolveConflict(ConflictPolicy.ABORT, false) },
            containerColor = palette.surface,
            title = { Text("File already exists", color = palette.text) },
            text = {
                Column {
                    Text("'${prompt.sourceName}' already exists at destination.", color = palette.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { applyAll = !applyAll }) {
                        Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                        Text("Apply to all conflicts", color = palette.text, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Row {
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.SKIP, applyAll) }) {
                            Text("Skip", color = palette.muted)
                        }
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.RENAME, applyAll) }) {
                            Text("Rename", color = palette.text)
                        }
                    }
                    Row {
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.ABORT, false) }) {
                            Text("Abort", color = palette.danger)
                        }
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.OVERWRITE, applyAll) }) {
                            Text("Overwrite", color = palette.accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            dismissButton = {},
        )
    }
}

private fun buildBentoRows(items: List<FileUiItem>): List<List<FileUiItem>> {
    val rows = mutableListOf<List<FileUiItem>>()
    var i = 0
    while (i < items.size) {
        val cur = items[i]
        if (cur.isWideBento) {
            rows += listOf(cur)
            i++
        } else if (i + 1 < items.size && !items[i + 1].isWideBento) {
            rows += listOf(cur, items[i + 1])
            i += 2
        } else {
            rows += listOf(cur)
            i++
        }
    }
    return rows
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BentoTile(
    item: FileUiItem,
    wide: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onBadgeClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = if (selected) palette.accentSoft else palette.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) palette.accent else palette.border),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (wide) {
            Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryIconBadge(item.category, selected, onBadgeClick)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.subtitleText, color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
                if (!selectionMode) {
                    IconButton(onClick = onMoreClick) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = palette.muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        } else {
            Column(modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    CategoryIconBadge(item.category, selected, onBadgeClick)
                    if (!selectionMode) {
                        IconButton(onClick = onMoreClick, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = palette.muted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Column(modifier = Modifier.fillMaxWidth().padding(end = 6.dp)) {
                    Text(item.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.sizeText, color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileUiItem,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onBadgeClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = if (selected) palette.accentSoft else palette.surface,
        border = BorderStroke(0.5.dp, if (selected) palette.accent else palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryIconBadge(item.category, selected, onBadgeClick)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, color = palette.text, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitleText, color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            }
            if (item.showChevron && !selectionMode) {
                Text("›", color = palette.muted, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            if (!selectionMode) {
                IconButton(onClick = onMoreClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Actions", tint = palette.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun CategoryIconBadge(
    category: FileCategory,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val (icon, tint) = when (category) {
        FileCategory.FOLDER -> Icons.Outlined.Folder to palette.accent
        FileCategory.AUDIO -> Icons.Outlined.AudioFile to Color(0xFF38BDF8)
        FileCategory.VIDEO -> Icons.Outlined.VideoFile to Color(0xFFF472B6)
        FileCategory.IMAGE -> Icons.Outlined.Image to Color(0xFF34D399)
        FileCategory.ARCHIVE_ZIP -> Icons.Outlined.FolderZip to palette.accent
        FileCategory.ARCHIVE_OTHER -> Icons.Outlined.Archive to palette.accentAlt
        FileCategory.MINECRAFT -> Icons.Outlined.Extension to palette.success
        FileCategory.APK -> Icons.Outlined.Android to palette.warning
        FileCategory.CODE_CONFIG -> Icons.Outlined.Code to Color(0xFFA78BFA)
        FileCategory.GENERIC -> Icons.Outlined.Description to palette.muted
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(if (selected) CircleShape else RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent else palette.bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (selected) Icons.Outlined.Check else icon,
            contentDescription = null,
            tint = if (selected) palette.onAccent else tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun BatchActionBtn(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = palette.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = palette.muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SheetActionRow(icon: ImageVector, label: String, highlight: Boolean = false, onClick: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = if (highlight) palette.accentSoft else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (highlight) palette.accent else palette.text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Text(label, color = if (highlight) palette.accent else palette.text, fontSize = 14.sp, fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}
