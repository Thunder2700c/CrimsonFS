package dev.crimsonfs.addons.media

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun TexturePreviewScreen(
    filePath: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val scope = rememberCoroutineScope()
    val file = remember(filePath) { File(filePath) }

    var decoded by remember(filePath) { mutableStateOf<DecodedTexture?>(null) }
    var bitmap by remember(filePath) { mutableStateOf<Bitmap?>(null) }
    var error by remember(filePath) { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(filePath) {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                require(file.length() <= 64L * 1024L * 1024L) { "Texture exceeds 64 MiB preview cap." }
                val tex = TextureDecoder.decode(file.name, file.readBytes()).getOrThrow()
                val bmp = Bitmap.createBitmap(tex.argbPixels, tex.width, tex.height, Bitmap.Config.ARGB_8888)
                tex to bmp
            }
        }
        res.onSuccess { (tex, bmp) ->
            decoded = tex
            bitmap = bmp
            error = null
        }.onFailure { error = it.message ?: "Failed to decode texture." }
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
                Text("Texture Previewer", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(file.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (bitmap == null && error == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
            }
            error?.let { Text(it, color = palette.danger, fontSize = 13.sp) }

            decoded?.let { tex ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "${tex.formatLabel} · ${tex.width}×${tex.height} · ${FileOps.formatBytes(file.length())}",
                        color = palette.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            bitmap?.let { bmp ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = file.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching {
                                    val outPng = FileOps.uniqueSiblingFile(file.parentFile!!, "${file.nameWithoutExtension}.png")
                                    val tmp = File(outPng.parentFile, "${outPng.name}.crimson.tmp")
                                    FileOutputStream(tmp).use { out ->
                                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                        out.fd.sync()
                                    }
                                    check(tmp.renameTo(outPng)) { "Could not save PNG." }
                                    outPng.name
                                }
                            }
                            res.onSuccess { onMessage("Exported $it") }
                                .onFailure { onMessage(it.message ?: "Export failed.") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Export as PNG", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
