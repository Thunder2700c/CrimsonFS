package dev.crimsonfs.addons.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.addons.inspectors.Checksums
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.OutputFormat
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Game Save & Mod Snapshot Vault:
 * Pins save/mod folders in SQLite, stores timestamped `tar.zst` snapshots + SHA-256 checksums,
 * and supports confirmed atomic rollback.
 */
@Composable
fun SnapshotVaultScreen(
    internalRoot: String,
    initialPinPath: String? = null,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember(context) { SnapshotVaultDb(context) }

    var pinned by remember { mutableStateOf<List<PinnedFolder>>(emptyList()) }
    var snapshots by remember { mutableStateOf<List<VaultSnapshot>>(emptyList()) }
    var newPinPath by remember(initialPinPath) { mutableStateOf(initialPinPath ?: "$internalRoot/games/com.mojang") }
    var newPinLabel by remember(initialPinPath) { mutableStateOf(initialPinPath?.let { File(it).name } ?: "Minecraft Saves") }
    var noteForFolder by remember { mutableStateOf<PinnedFolder?>(null) }
    var rollbackTarget by remember { mutableStateOf<VaultSnapshot?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    suspend fun reload() {
        val (p, s) = withContext(Dispatchers.IO) { db.listPinned() to db.listSnapshots() }
        pinned = p
        snapshots = s
    }

    LaunchedEffect(Unit) { reload() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Snapshot Vault", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Compressed tar.zst save & mod backups with SHA-256", color = palette.muted, fontSize = 11.5.sp)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pin a game save or mod folder", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        OutlinedTextField(
                            value = newPinLabel,
                            onValueChange = { newPinLabel = it },
                            label = { Text("Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newPinPath,
                            onValueChange = { newPinPath = it },
                            label = { Text("Folder path") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                val p = newPinPath.trim()
                                val l = newPinLabel.trim().ifEmpty { File(p).name }
                                scope.launch {
                                    withContext(Dispatchers.IO) { db.pinFolder(l, p) }
                                    reload()
                                    onMessage("Pinned '$l'")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Pin folder", fontWeight = FontWeight.Bold) }
                    }
                }
            }

            if (pinned.isNotEmpty()) {
                item { Text("Pinned Folders (${pinned.size})", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                items(pinned, key = { "pin_${it.id}" }) { pf ->
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pf.label, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(pf.path, color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { db.unpinFolder(pf.id) }
                                        reload()
                                    }
                                }) { Icon(Icons.Outlined.Delete, contentDescription = "Unpin", tint = palette.muted) }
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { noteForFolder = pf },
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (busy) "Snapshotting…" else "Create tar.zst snapshot", color = palette.accent, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            item { Text("Snapshots (${snapshots.size})", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            if (snapshots.isEmpty()) {
                item { Text("No snapshots yet. Pin a folder and create one before updating mods or shaders.", color = palette.muted, fontSize = 12.5.sp) }
            }
            items(snapshots, key = { "snap_${it.id}" }) { snap ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(snap.note.ifBlank { File(snap.folderPath).name }, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text("${FileOps.formatBytes(snap.sizeBytes)} · ${FileOps.formatShortDate(snap.createdAtMs)}", color = palette.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                        Text("SHA-256: ${snap.sha256.take(24)}…", color = palette.muted, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { rollbackTarget = snap },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text("Rollback", color = palette.warning, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            File(snap.archivePath).delete()
                                            db.deleteSnapshot(snap.id)
                                        }
                                        reload()
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                            ) { Text("Delete", color = palette.danger) }
                        }
                    }
                }
            }
        }
    }

    noteForFolder?.let { pf ->
        var note by remember { mutableStateOf("Before update") }
        AlertDialog(
            onDismissRequest = { noteForFolder = null },
            containerColor = palette.surface,
            title = { Text("Create snapshot: ${pf.label}", color = palette.text) },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    noteForFolder = null
                    busy = true
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                val srcDir = File(pf.path)
                                require(srcDir.isDirectory) { "Folder does not exist or cannot be accessed: ${pf.path}" }
                                require(CrimsonNative.isLoaded) { "Native CrimsonFS engine unavailable." }
                                val vaultDir = File(context.filesDir, "snapshots").apply { mkdirs() }
                                val outFile = File(vaultDir, "snap_${pf.id}_${System.currentTimeMillis()}.tar.zst")
                                val tmpOut = File("${outFile.absolutePath}.crimson.tmp")
                                val lines = srcDir.walkTopDown().filter { it.isFile }.map { f ->
                                    val rel = f.relativeTo(srcDir).path.replace('\\', '/')
                                    "$rel|${f.absolutePath}"
                                }.toList()
                                require(lines.isNotEmpty()) { "Folder is empty." }
                                val outBytes = LongArray(1)
                                val rc = CrimsonNative.nativeStreamCreateArchive(
                                    tmpOut.absolutePath.encodeToByteArray(),
                                    OutputFormat.TAR_ZST.code,
                                    lines.joinToString("\n").encodeToByteArray(),
                                    0L,
                                    0L,
                                    outBytes,
                                )
                                check(rc == 0 && tmpOut.exists()) { "Snapshot compression failed (code $rc)." }
                                check(tmpOut.renameTo(outFile)) { "Could not commit snapshot file." }
                                val sha = Checksums.sha256Only(outFile)
                                db.recordSnapshot(pf.id, pf.path, note.trim(), outFile.absolutePath, sha, outFile.length())
                            }
                        }
                        busy = false
                        reload()
                        res.onSuccess { onMessage("Snapshot saved with SHA-256") }
                            .onFailure { onMessage(it.message ?: "Snapshot failed.") }
                    }
                }) { Text("Save", color = palette.accent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { noteForFolder = null }) { Text("Cancel", color = palette.muted) } },
        )
    }

    rollbackTarget?.let { snap ->
        AlertDialog(
            onDismissRequest = { rollbackTarget = null },
            containerColor = palette.surface,
            title = { Text("Rollback snapshot?", color = palette.text) },
            text = {
                Text(
                    "Verifies SHA-256 and extracts '${snap.note.ifBlank { File(snap.folderPath).name }}' over:\n${snap.folderPath}\n\nExisting files with matching names will be overwritten.",
                    color = palette.muted,
                    fontSize = 12.5.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    rollbackTarget = null
                    busy = true
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                val arch = File(snap.archivePath)
                                require(arch.isFile) { "Snapshot file missing." }
                                val actualSha = Checksums.sha256Only(arch)
                                check(actualSha.equals(snap.sha256, ignoreCase = true)) { "Snapshot SHA-256 mismatch! Aborting rollback." }
                                val dest = File(snap.folderPath).apply { mkdirs() }
                                val stats = LongArray(3)
                                val rc = CrimsonNative.nativeStreamExtract(
                                    arch.absolutePath.encodeToByteArray(),
                                    dest.absolutePath.encodeToByteArray(),
                                    ConflictPolicy.OVERWRITE.code,
                                    0L,
                                    0L,
                                    stats,
                                )
                                check(rc == 0) { "Rollback extraction failed (code $rc)." }
                                stats[0]
                            }
                        }
                        busy = false
                        res.onSuccess { count -> onMessage("Rolled back $count files successfully") }
                            .onFailure { onMessage(it.message ?: "Rollback failed.") }
                    }
                }) { Text("Rollback", color = palette.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { rollbackTarget = null }) { Text("Cancel", color = palette.muted) } },
        )
    }
}
