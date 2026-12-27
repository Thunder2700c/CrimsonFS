package dev.crimsonfs.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.ArchiveEntry
import dev.crimsonfs.core.ArchiveSummary
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.CrimsonNative
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.TransferManager
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ArchiveScreen(
    archivePath: String,
    onBack: () -> Unit,
    onStartExtract: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val name = remember(archivePath) { File(archivePath).name }

    var summary by remember { mutableStateOf<ArchiveSummary?>(null) }
    var entries by remember { mutableStateOf<List<ArchiveEntry>>(emptyList()) }

    LaunchedEffect(archivePath) {
        withContext(Dispatchers.IO) {
            summary = CrimsonNative.inspectArchive(archivePath)
            entries = CrimsonNative.listEntries(archivePath)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Text(name, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }

        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                val info = summary?.let { "${it.entryCount} items · ${FileOps.formatBytes(it.totalUncompressedBytes)} extracted" } ?: "Inspecting archive…"
                Text(info, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                if (summary?.hasEntryOver4GiB == true) {
                    Spacer(Modifier.height(4.dp))
                    Text("Contains a file over 4 GB (requires exFAT / internal storage).", color = palette.warning, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val dest = File(archivePath).parent ?: return@Button
                            TransferManager.startExtract(context, archivePath, dest, ConflictPolicy.OVERWRITE)
                            onStartExtract()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Extract here")
                    }
                    OutlinedButton(
                        onClick = {
                            val dest = File(archivePath).parent + "/" + FileOps.splitStemAndExt(File(archivePath).name).stem
                            TransferManager.startExtract(context, archivePath, dest, ConflictPolicy.RENAME)
                            onStartExtract()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Extract to folder", color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Contents", color = palette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(
                items = entries,
                key = { it.path },
                contentType = { if (it.isDir) 0 else 1 },
            ) { e ->
                Surface(
                    color = palette.surface,
                    border = BorderStroke(0.5.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(e.path, color = palette.text, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (e.isDir) "Folder" else FileOps.formatBytes(e.sizeBytes),
                                color = palette.muted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
            if (entries.isEmpty() && !CrimsonNative.isLoaded) {
                item {
                    Text(
                        "Native CrimsonFS engine loads in the arm64-v8a build compiled by GitHub Actions.",
                        color = palette.muted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}
