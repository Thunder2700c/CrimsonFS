package dev.crimsonfs.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_INLINE_TEXT_BYTES = 2L * 1024L * 1024L

/**
 * Async UTF-8 text/code/config viewer & editor supporting ANY extension (and extensionless files).
 * All disk reads and atomic temp-sibling saves run strictly on `Dispatchers.IO`.
 */
@Composable
fun TextEditorDialog(
    file: File,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val scope = rememberCoroutineScope()

    var text by remember(file) { mutableStateOf("") }
    var loading by remember(file) { mutableStateOf(true) }
    var editable by remember(file) { mutableStateOf(false) }
    var statusNote by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val len = file.length()
                when {
                    len > MAX_INLINE_TEXT_BYTES -> Triple(
                        "File is ${FileOps.formatBytes(len)} — too large to edit inline (>2 MB). Use Open with… for huge logs.",
                        false,
                        "Read-only preview",
                    )
                    !file.canRead() -> Triple("Cannot read ${file.name}", false, null)
                    else -> {
                        val content = file.readText(Charsets.UTF_8)
                        val isBinary = !FileOps.isLikelyTextFile(file)
                        val note = if (isBinary) "Contains binary bytes — opened read-only" else null
                        Triple(content, !isBinary && file.canWrite(), note)
                    }
                }
            }.getOrElse { e -> Triple("Could not read file: ${e.message}", false, null) }
        }
        text = loaded.first
        editable = loaded.second
        statusNote = loaded.third
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.text,
        title = { Text(file.name, fontSize = 16.sp) },
        text = {
            if (loading) {
                Text("Loading…", color = palette.muted, fontSize = 13.sp)
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (editable) text = it },
                    readOnly = !editable,
                    supportingText = statusNote?.let { note -> { Text(note, color = palette.warning, fontSize = 11.sp) } },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = palette.text,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 380.dp),
                )
            }
        },
        confirmButton = {
            if (!loading && editable) {
                TextButton(
                    onClick = {
                        val snapshot = text
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                val tmp = File(file.parentFile, "${file.name}.crimson.tmp")
                                runCatching {
                                    tmp.writeText(snapshot, Charsets.UTF_8)
                                    if (!tmp.renameTo(file)) {
                                        if (file.exists()) file.delete()
                                        if (!tmp.renameTo(file)) {
                                            file.writeText(snapshot, Charsets.UTF_8)
                                            tmp.delete()
                                        }
                                    }
                                }.onFailure { tmp.delete() }
                            }
                            if (result.isSuccess) {
                                onSaved("Saved ${file.name}")
                            } else {
                                onSaved("Save failed: ${result.exceptionOrNull()?.message}")
                            }
                        }
                    },
                ) {
                    Text("Save", color = palette.accent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.muted)
            }
        },
    )
}
