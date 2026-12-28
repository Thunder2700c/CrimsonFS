package dev.crimsonfs.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.addons.zip4j.ArchivePasswordDialog
import dev.crimsonfs.addons.zip4j.Zip4jManager
import dev.crimsonfs.addons.zip4j.Zip4jResult
import dev.crimsonfs.core.ArchiveBrowserRow
import dev.crimsonfs.core.ArchiveEntry
import dev.crimsonfs.core.ArchiveSummary
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.TransferManager
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val ARCHIVE_PAGE_SIZE = 2000L

/**
 * ZArchiver-style nested archive browser: shows one folder level at a time inside `.zip`,
 * `.tar*`, `.7z`, `.iso`, and `.mc*`, with hardware/gesture Back stepping up folder-by-folder,
 * bounded paginated entry loading (never OOMs on giant archives), and a one-tap CRC/safety
 * integrity Test button powered by Blood `crimson-core`.
 */
@Composable
fun ArchiveScreen(
    archivePath: String,
    defaultExtractConflict: ConflictPolicy,
    onBack: () -> Unit,
    onStartTransfer: () -> Unit,
    onOpenPackStudio: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val archiveFile = remember(archivePath) { File(archivePath) }
    val name = remember(archivePath) { archiveFile.name }
    val lowerName = remember(name) { name.lowercase() }
    val isEditableZip = remember(lowerName) {
        lowerName.endsWith(".zip") || lowerName.endsWith(".mcpack") || lowerName.endsWith(".mcaddon")
    }
    val isBedrockPack = remember(lowerName) {
        lowerName.endsWith(".mcpack") || lowerName.endsWith(".mcaddon")
    }

    var isEncrypted by remember(archivePath) { mutableStateOf(false) }
    var isSplit by remember(archivePath) { mutableStateOf(false) }
    var pwDialogDest by remember { mutableStateOf<String?>(null) }
    var pwError by remember { mutableStateOf<String?>(null) }
    var editingEntryPath by remember { mutableStateOf<String?>(null) }
    var editingEntryText by remember { mutableStateOf("") }
    var currentPrefix by remember(archivePath) { mutableStateOf("") }
    var reloadTick by remember { mutableStateOf(0) }

    val addFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                var pickedName = "added_file"
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) pickedName = c.getString(0) ?: pickedName
                }
                val tmp = File(context.cacheDir, "zip_add_${System.nanoTime()}_$pickedName")
                try {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        tmp.outputStream().use { out -> inp.copyTo(out, 256 * 1024) }
                    } ?: return@withContext Zip4jResult.Error("Could not read selected file.")
                    val entryPath = "$currentPrefix$pickedName"
                    Zip4jManager.addFileInPlace(archiveFile, entryPath, tmp).let { r ->
                        if (r is Zip4jResult.Ok) Zip4jResult.Ok(pickedName) else r as Zip4jResult.Error
                    }
                } finally {
                    tmp.delete()
                }
            }
            when (res) {
                is Zip4jResult.Ok -> {
                    reloadTick++
                    onMessage("Added ${res.value} to $name")
                }
                is Zip4jResult.Error -> onMessage(res.message)
            }
        }
    }

    var summary by remember(archivePath) { mutableStateOf<ArchiveSummary?>(null) }
    var allEntries by remember(archivePath) { mutableStateOf<List<ArchiveEntry>>(emptyList()) }
    var nextOffset by remember(archivePath) { mutableLongStateOf(0L) }
    var hasMore by remember(archivePath) { mutableStateOf(false) }
    var pageTruncated by remember(archivePath) { mutableStateOf(false) }
    var loadingMore by remember(archivePath) { mutableStateOf(false) }
    var visibleRows by remember(archivePath) { mutableStateOf<List<ArchiveBrowserRow>>(emptyList()) }
    var loading by remember(archivePath) { mutableStateOf(true) }

    // Hardware / gesture Back steps up inside the archive before closing ArchiveScreen.
    BackHandler {
        if (currentPrefix.isNotEmpty()) {
            currentPrefix = FileOps.parentArchivePrefix(currentPrefix)
        } else {
            onBack()
        }
    }

    LaunchedEffect(archivePath, reloadTick) {
        loading = true
        val fileSize = withContext(Dispatchers.IO) { runCatching { archiveFile.length() }.getOrDefault(0L) }
        val skipSummary = FileOps.shouldSkipPreScan(archivePath, fileSize)
        val (enc, split) = withContext(Dispatchers.IO) {
            if (isEditableZip) {
                Zip4jManager.isEncrypted(archiveFile) to Zip4jManager.isSplitArchive(archiveFile)
            } else {
                false to false
            }
        }
        isEncrypted = enc
        isSplit = split
        val (sum, page) = withContext(Dispatchers.IO) {
            val s = if (skipSummary || enc) null else CrimsonNative.inspectArchive(archivePath)
            val p = CrimsonNative.listEntriesPage(archivePath, 0L, ARCHIVE_PAGE_SIZE)
            s to p
        }
        summary = sum
        if (page != null) {
            allEntries = page.entries
            nextOffset = page.nextOffset
            hasMore = page.hasMore
            pageTruncated = page.truncated
        } else {
            allEntries = emptyList()
            nextOffset = 0L
            hasMore = false
            pageTruncated = false
        }
        loading = false
    }

    LaunchedEffect(allEntries, currentPrefix) {
        visibleRows = withContext(Dispatchers.Default) {
            FileOps.buildArchiveFolderView(allEntries, currentPrefix)
        }
    }

    val crumbs = remember(currentPrefix, name) {
        val list = mutableListOf(name to "")
        var acc = ""
        for (seg in currentPrefix.trim('/').split('/').filter { it.isNotEmpty() }) {
            acc = "$acc$seg/"
            list += seg to acc
        }
        list
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                if (currentPrefix.isNotEmpty()) currentPrefix = FileOps.parentArchivePrefix(currentPrefix)
                else onBack()
            }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isEncrypted) {
                        Icon(Icons.Outlined.Lock, contentDescription = "Encrypted", tint = palette.warning, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(name, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val meta = summary?.let { "${it.entryCount} items · ${FileOps.formatBytes(it.totalUncompressedBytes)} extracted" }
                    ?: if (loading) "Scanning archive…" else if (isEncrypted) "Encrypted ZIP (AES-256 / password)" else "Archive ready"
                Text(meta, color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            }
            if (isBedrockPack) {
                IconButton(onClick = { onOpenPackStudio(archivePath) }) {
                    Icon(Icons.Outlined.Extension, contentDescription = "Pack Studio", tint = palette.success)
                }
            }
            if (isEditableZip && !isSplit && !isEncrypted) {
                IconButton(onClick = { addFileLauncher.launch("*/*") }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add file to archive", tint = palette.text)
                }
            }
            IconButton(onClick = {
                TransferManager.startTestArchive(context, archivePath)
                onStartTransfer()
            }) {
                Icon(Icons.Outlined.VerifiedUser, contentDescription = "Test archive", tint = palette.accent)
            }
        }

        // Archive path breadcrumbs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(crumbs) { idx, (label, prefix) ->
                val isLast = idx == crumbs.lastIndex
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (idx > 0) {
                        Text("›", color = palette.muted, fontSize = 12.sp)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        label,
                        color = if (isLast) palette.text else palette.muted,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isLast) palette.surface else Color.Transparent)
                            .clickable { currentPrefix = prefix }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Action strip
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                if (summary?.hasEntryOver4GiB == true) {
                    Text("Contains a file > 4 GB · Works on internal storage & exFAT (FAT32 SD cards max 4 GB).", color = palette.warning, fontSize = 11.5.sp)
                    Spacer(Modifier.height(6.dp))
                }
                if (hasMore) {
                    val countNote = summary?.let { " of ${it.entryCount}" } ?: ""
                    val sizeNote = if (pageTruncated) " (page capped at 2 MiB JSON)" else ""
                    Text(
                        "Showing ${allEntries.size}$countNote entries$sizeNote. Load more to browse further — Extract here extracts ALL entries with no limit.",
                        color = palette.warning,
                        fontSize = 11.5.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val dest = File(archivePath).parent ?: return@Button
                            if (isEncrypted || isSplit) {
                                pwError = null
                                if (isEncrypted) {
                                    pwDialogDest = dest
                                } else {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { Zip4jManager.extractZip(archiveFile, File(dest)) }
                                        when (res) {
                                            is Zip4jResult.Ok -> onMessage("Extracted ${res.value} entries")
                                            is Zip4jResult.Error -> onMessage(res.message)
                                        }
                                    }
                                }
                            } else {
                                TransferManager.startExtract(context, archivePath, dest, defaultExtractConflict)
                                onStartTransfer()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isEncrypted) "Unlock & extract" else "Extract here", fontSize = 13.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val dest = File(archivePath).parent + "/" + FileOps.splitStemAndExt(File(archivePath).name).stem
                            if (isEncrypted) {
                                pwError = null
                                pwDialogDest = dest
                            } else {
                                TransferManager.startExtract(context, archivePath, dest, ConflictPolicy.RENAME)
                                onStartTransfer()
                            }
                        },
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Extract to folder", color = palette.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (currentPrefix.isNotEmpty()) {
                item(key = "..") {
                    Surface(
                        color = palette.surface,
                        border = BorderStroke(0.5.dp, palette.border),
                        modifier = Modifier.fillMaxWidth().clickable {
                            currentPrefix = FileOps.parentArchivePrefix(currentPrefix)
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(palette.bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.Folder, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Text("..", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("Parent folder", color = palette.muted, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            items(
                items = visibleRows,
                key = { it.fullPath },
                contentType = { if (it.isDir) 0 else 1 },
            ) { row ->
                Surface(
                    color = palette.surface,
                    border = BorderStroke(0.5.dp, palette.border),
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (row.isDir) {
                            currentPrefix = row.fullPath
                        } else if (isEditableZip && !isSplit && !isEncrypted && row.sizeBytes <= 2L * 1024L * 1024L && FileOps.isEditableText(row.name)) {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { Zip4jManager.readEntryBytes(archiveFile, row.fullPath) }
                                when (res) {
                                    is Zip4jResult.Ok -> {
                                        editingEntryPath = row.fullPath
                                        editingEntryText = res.value.decodeToString()
                                    }
                                    is Zip4jResult.Error -> onMessage(res.message)
                                }
                            }
                        } else {
                            onMessage("Use Extract here / Extract to folder to unpack ${row.name}")
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(palette.bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (row.isDir) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = if (row.isDir) palette.accent else palette.muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.name, color = palette.text, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = if (row.isDir) {
                                "${row.childCount} item${if (row.childCount == 1) "" else "s"} · ${FileOps.formatBytes(row.sizeBytes)}"
                            } else {
                                FileOps.formatBytes(row.sizeBytes)
                            }
                            Text(sub, color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (row.isDir) {
                            Text("›", color = palette.muted, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 6.dp))
                        } else if (isEditableZip && !isSplit && !isEncrypted) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            Zip4jManager.removeEntryInPlace(archiveFile, row.fullPath)
                                        }
                                        when (res) {
                                            is Zip4jResult.Ok -> {
                                                reloadTick++
                                                onMessage("Removed ${row.name}")
                                            }
                                            is Zip4jResult.Error -> onMessage(res.message)
                                        }
                                    }
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete entry", tint = palette.muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            if (hasMore) {
                item(key = "__load_more__") {
                    OutlinedButton(
                        enabled = !loadingMore,
                        onClick = {
                            loadingMore = true
                            scope.launch {
                                val next = withContext(Dispatchers.IO) {
                                    CrimsonNative.listEntriesPage(archivePath, nextOffset, ARCHIVE_PAGE_SIZE)
                                }
                                if (next != null) {
                                    allEntries = allEntries + next.entries
                                    nextOffset = next.nextOffset
                                    hasMore = next.hasMore
                                    pageTruncated = next.truncated
                                }
                                loadingMore = false
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    ) {
                        Text(
                            if (loadingMore) "Loading…" else "Load next ${ARCHIVE_PAGE_SIZE.toInt()} entries",
                            color = palette.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            if (!loading && visibleRows.isEmpty()) {
                item {
                    Text(
                        if (!CrimsonNative.isLoaded) "Native CrimsonFS engine unavailable."
                        else "Folder is empty.",
                        color = palette.muted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }

    pwDialogDest?.let { dest ->
        ArchivePasswordDialog(
            archiveName = name,
            errorText = pwError,
            onDismiss = { pwDialogDest = null; pwError = null },
            onSubmit = { pw ->
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        Zip4jManager.extractZip(archiveFile, File(dest), pw)
                    }
                    when (res) {
                        is Zip4jResult.Ok -> {
                            pwDialogDest = null
                            pwError = null
                            onMessage("Extracted ${res.value} encrypted entries")
                        }
                        is Zip4jResult.Error -> {
                            if (res.wrongPassword) pwError = res.message
                            else {
                                pwDialogDest = null
                                onMessage(res.message)
                            }
                        }
                    }
                }
            },
        )
    }

    editingEntryPath?.let { entryPath ->
        AlertDialog(
            onDismissRequest = { editingEntryPath = null },
            containerColor = palette.surface,
            title = { Text("Edit in place: ${File(entryPath).name}", color = palette.text, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = editingEntryText,
                    onValueChange = { editingEntryText = it },
                    minLines = 6,
                    maxLines = 14,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val bytes = editingEntryText.encodeToByteArray()
                    editingEntryPath = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            Zip4jManager.replaceEntryBytesInPlace(archiveFile, entryPath, bytes)
                        }
                        when (res) {
                            is Zip4jResult.Ok -> {
                                reloadTick++
                                onMessage("Updated $entryPath atomically")
                            }
                            is Zip4jResult.Error -> onMessage(res.message)
                        }
                    }
                }) { Text("Save", color = palette.accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editingEntryPath = null }) { Text("Cancel", color = palette.muted) } },
        )
    }
}
