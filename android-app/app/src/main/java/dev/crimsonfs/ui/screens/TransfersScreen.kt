package dev.crimsonfs.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.ConflictPolicy
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.TransferManager
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

@Composable
fun TransfersScreen() {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val job by TransferManager.jobState.collectAsState()
    val conflict by TransferManager.conflictPrompt.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .padding(16.dp),
    ) {
        Text("Transfers", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(14.dp))

        if (job.title.isEmpty()) {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("No active transfers", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Copies, moves, and large archive jobs stream safely in the background with live progress and instant cancel.", color = palette.muted, fontSize = 12.5.sp)
                }
            }
        } else {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (job.isError) palette.danger else palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(job.title, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(job.statusText, color = if (job.isError) palette.danger else palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (job.currentFile.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(job.currentFile, color = palette.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (job.active) {
                        Spacer(Modifier.height(12.dp))
                        if (job.bytesTotal > 0L) {
                            val frac = (job.bytesDone.toFloat() / job.bytesTotal.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { frac },
                                color = palette.accent,
                                trackColor = palette.surfaceRaised,
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)),
                            )
                        } else {
                            LinearProgressIndicator(
                                color = palette.accent,
                                trackColor = palette.surfaceRaised,
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val leftLabel = if (job.bytesTotal > 0L) {
                            "${FileOps.formatBytes(job.bytesDone)} / ${FileOps.formatBytes(job.bytesTotal)}"
                        } else {
                            "${FileOps.formatBytes(job.bytesDone)} · ${FileOps.formatDuration(job.elapsedSec)}"
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(leftLabel, color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Text("${FileOps.formatBytes(job.speedBytesPerSec)}/s", color = palette.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { TransferManager.cancelActive(context) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Cancel", color = palette.danger, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    conflict?.let { prompt ->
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
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.SKIP, applyAll) }) { Text("Skip", color = palette.muted) }
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.RENAME, applyAll) }) { Text("Rename", color = palette.text) }
                    }
                    Row {
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.ABORT, false) }) { Text("Abort", color = palette.danger) }
                        TextButton(onClick = { TransferManager.resolveConflict(ConflictPolicy.OVERWRITE, applyAll) }) { Text("Overwrite", color = palette.accent, fontWeight = FontWeight.Bold) }
                    }
                }
            },
            dismissButton = {},
        )
    }
}
