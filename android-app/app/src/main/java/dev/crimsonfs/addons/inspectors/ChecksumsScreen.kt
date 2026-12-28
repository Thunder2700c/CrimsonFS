package dev.crimsonfs.addons.inspectors

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ChecksumsScreen(
    filePath: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val clipboard = LocalClipboardManager.current
    val file = remember(filePath) { File(filePath) }

    var sums by remember(filePath) { mutableStateOf<FileChecksums?>(null) }
    var error by remember(filePath) { mutableStateOf<String?>(null) }
    var expected by remember { mutableStateOf("") }

    BackHandler { onBack() }

    LaunchedEffect(filePath) {
        val result = withContext(Dispatchers.IO) {
            runCatching { Checksums.compute(file) { !isActive } }
        }
        result.onSuccess { sums = it }.onFailure { error = it.message ?: "Hash calculation failed." }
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
                Text("Checksums", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(file.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val s = sums
            if (s == null && error == null) {
                Text("Streaming file in 256 KiB chunks…", color = palette.muted, fontSize = 13.sp)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.surfaceRaised)
            }
            error?.let {
                Text(it, color = palette.danger, fontSize = 13.sp)
            }
            if (s != null) {
                listOf("CRC32" to s.crc32, "MD5" to s.md5, "SHA-1" to s.sha1, "SHA-256" to s.sha256).forEach { (algo, value) ->
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(algo, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                Spacer(Modifier.height(2.dp))
                                Text(value, color = palette.text, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
                            }
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(value))
                                onMessage("Copied $algo")
                            }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy $algo", tint = palette.muted)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = expected,
                    onValueChange = { expected = it },
                    label = { Text("Compare expected hash") },
                    trailingIcon = {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { expected = it.trim() }
                        }) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste hash", tint = palette.muted)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val matchResult = Checksums.matchesExpected(s, expected)
                if (matchResult != null) {
                    val ok = matchResult.isNotEmpty()
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (ok) palette.success else palette.danger),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (ok) "MATCH ($matchResult)" else "MISMATCH — hash does not match any algorithm above.",
                            color = if (ok) palette.success else palette.danger,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}
