package dev.crimsonfs.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.service.ArchiveTransferService
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

@Composable
fun TransfersScreen() {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val job by ArchiveTransferService.jobState.collectAsState()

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
                    Text("Large extractions run safely in the background with live progress and instant cancel.", color = palette.muted, fontSize = 12.5.sp)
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
                        val frac = if (job.bytesTotal > 0L) (job.bytesDone.toFloat() / job.bytesTotal.toFloat()).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(
                            progress = { frac },
                            color = palette.accent,
                            trackColor = palette.surfaceRaised,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${formatBytes(job.bytesDone)} / ${formatBytes(job.bytesTotal)}", color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Text("${formatBytes(job.speedBytesPerSec)}/s", color = palette.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { ArchiveTransferService.requestCancel(context) },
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
}
