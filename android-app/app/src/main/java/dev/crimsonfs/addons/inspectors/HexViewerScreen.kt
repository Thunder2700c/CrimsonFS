package dev.crimsonfs.addons.inspectors

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.io.RandomAccessFile

/**
 * Memory-safe paginated random-access hex + ASCII viewer.
 * Reads only 4 / 8 / 16 KiB windows via `RandomAccessFile` — works on 100 GB files with flat RAM.
 */
@Composable
fun HexViewerScreen(
    filePath: String,
    onBack: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val file = remember(filePath) { File(filePath) }
    var fileSize by remember(filePath) { mutableLongStateOf(0L) }
    var offset by remember(filePath) { mutableLongStateOf(0L) }
    var windowBytes by remember { mutableIntStateOf(4096) }
    var jumpHex by remember { mutableStateOf("") }
    var lines by remember(filePath) { mutableStateOf<List<String>>(emptyList()) }
    var error by remember(filePath) { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(filePath, offset, windowBytes) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val len = raf.length()
                    val clampedOff = offset.coerceIn(0L, maxOf(0L, len - 1L))
                    raf.seek(clampedOff)
                    val toRead = minOf(windowBytes.toLong(), maxOf(0L, len - clampedOff)).toInt()
                    val buf = ByteArray(toRead)
                    if (toRead > 0) raf.readFully(buf)
                    val out = mutableListOf<String>()
                    var i = 0
                    while (i < toRead) {
                        val addr = "%08X".format(clampedOff + i)
                        val hexSb = StringBuilder()
                        val ascSb = StringBuilder()
                        for (c in 0 until 8) {
                            if (i + c < toRead) {
                                val b = buf[i + c].toInt() and 0xFF
                                hexSb.append("%02X ".format(b))
                                ascSb.append(if (b in 0x20..0x7E) b.toChar() else '.')
                            } else {
                                hexSb.append("   ")
                            }
                        }
                        out += "$addr  $hexSb $ascSb"
                        i += 8
                    }
                    len to out
                }
            }
        }
        loaded.onSuccess { (len, out) ->
            fileSize = len
            lines = out
            error = null
        }.onFailure { error = it.message ?: "Could not read file." }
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
                Text("Hex Viewer", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("${file.name} · ${FileOps.formatBytes(fileSize)}", color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            listOf(4096 to "4K", 8192 to "8K", 16384 to "16K").forEach { (sz, lbl) ->
                TextButton(onClick = { windowBytes = sz }) {
                    Text(lbl, color = if (windowBytes == sz) palette.accent else palette.muted, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = jumpHex,
                onValueChange = { jumpHex = it },
                placeholder = { Text("Jump hex offset (e.g. 1000)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                val parsed = jumpHex.trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)
                if (parsed != null) offset = parsed.coerceIn(0L, maxOf(0L, fileSize - 1L))
            }) { Text("Go") }
        }

        error?.let { Text(it, color = palette.danger, modifier = Modifier.padding(12.dp), fontSize = 13.sp) }

        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(10.dp),
                modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),
            ) {
                items(lines.size) { idx ->
                    Text(lines[idx], color = palette.text, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(enabled = offset > 0L, onClick = { offset = maxOf(0L, offset - windowBytes) }) { Text("Prev") }
            Text("0x%X".format(offset), color = palette.muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            OutlinedButton(enabled = offset + windowBytes < fileSize, onClick = { offset += windowBytes }) { Text("Next") }
        }
    }
}
