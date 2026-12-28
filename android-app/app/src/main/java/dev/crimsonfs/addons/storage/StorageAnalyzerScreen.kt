package dev.crimsonfs.addons.storage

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class StorageBreakdown(
    val totalBytes: Long,
    val categories: List<Pair<String, Long>>,
    val largestFiles: List<Pair<File, Long>>,
    val topFolders: List<Pair<String, Long>>,
)

@Composable
fun StorageAnalyzerScreen(
    rootDir: String,
    onBack: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    var data by remember(rootDir) { mutableStateOf<StorageBreakdown?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(rootDir) {
        data = withContext(Dispatchers.IO) {
            val root = File(rootDir)
            val catMap = linkedMapOf(
                "Video" to 0L, "Audio" to 0L, "Archives" to 0L,
                "APKs" to 0L, "Images" to 0L, "Documents" to 0L, "Other" to 0L,
            )
            val topDirMap = HashMap<String, Long>()
            val largest = mutableListOf<Pair<File, Long>>()
            var total = 0L

            for (f in root.walkTopDown()) {
                if (!f.isFile) continue
                val sz = f.length()
                total += sz
                val ext = f.extension.lowercase()
                val cat = when (ext) {
                    "mp4", "mkv", "webm", "mov", "avi", "m4v" -> "Video"
                    "mp3", "flac", "wav", "ogg", "m4a", "aac", "opus" -> "Audio"
                    "zip", "tar", "gz", "xz", "zst", "lz4", "7z", "rar", "iso", "mcpack", "mcaddon", "mcworld" -> "Archives"
                    "apk", "apks", "apkm", "xapk" -> "APKs"
                    "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "tga", "dds" -> "Images"
                    "pdf", "txt", "md", "doc", "docx", "json", "xml", "csv" -> "Documents"
                    else -> "Other"
                }
                catMap[cat] = (catMap[cat] ?: 0L) + sz
                val relFirst = f.relativeTo(root).path.substringBefore(File.separatorChar)
                topDirMap[relFirst] = (topDirMap[relFirst] ?: 0L) + sz
                if (largest.size < 25 || sz > largest.last().second) {
                    largest += f to sz
                    largest.sortByDescending { it.second }
                    if (largest.size > 25) largest.removeAt(largest.lastIndex)
                }
            }
            StorageBreakdown(
                totalBytes = total,
                categories = catMap.entries.sortedByDescending { it.value }.map { it.key to it.value },
                largestFiles = largest,
                topFolders = topDirMap.entries.sortedByDescending { it.value }.take(12).map { it.key to it.value },
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Storage Analyzer", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(rootDir, color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        val d = data
        if (d == null) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Scanning storage on background thread…", color = palette.muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Text("By Category (${FileOps.formatBytes(d.totalBytes)} scanned)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                items(d.categories, key = { "cat_${it.first}" }) { (label, bytes) ->
                    val frac = if (d.totalBytes > 0L) (bytes.toFloat() / d.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    Surface(color = palette.surface, shape = RoundedCornerShape(10.dp), border = BorderStroke(0.5.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(FileOps.formatBytes(bytes), color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(5.dp))
                            LinearProgressIndicator(
                                progress = { frac },
                                color = palette.accent,
                                trackColor = palette.surfaceRaised,
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                            )
                        }
                    }
                }
                item { Text("Top Folders", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
                items(d.topFolders, key = { "dir_${it.first}" }) { (name, bytes) ->
                    Surface(color = palette.surface, shape = RoundedCornerShape(10.dp), border = BorderStroke(0.5.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = palette.text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(FileOps.formatBytes(bytes), color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                item { Text("Largest Files (Top 25)", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
                items(d.largestFiles, key = { "lg_${it.first.absolutePath}" }) { (f, bytes) ->
                    Surface(color = palette.surface, shape = RoundedCornerShape(10.dp), border = BorderStroke(0.5.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(f.name, color = palette.text, fontSize = 12.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(FileOps.formatBytes(bytes), color = palette.accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}
