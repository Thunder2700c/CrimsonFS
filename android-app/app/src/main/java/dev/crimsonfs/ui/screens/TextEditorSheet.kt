package dev.crimsonfs.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import java.io.File

/**
 * Lightweight text/JSON/config viewer & editor using atomic temp-sibling write + rename.
 */
@Composable
fun TextEditorDialog(
    file: File,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    var text by remember(file) {
        mutableStateOf(
            runCatching {
                if (file.length() <= 512_000L) file.readText() else "File too large to edit inline (>500 KB)."
            }.getOrElse { "Could not read file: ${it.message}" },
        )
    }
    val editable = file.length() <= 512_000L && file.canWrite()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.text,
        title = { Text(file.name, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (editable) text = it },
                readOnly = !editable,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = palette.text,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 380.dp),
            )
        },
        confirmButton = {
            if (editable) {
                TextButton(
                    onClick = {
                        runCatching {
                            val tmp = File(file.parentFile, "${file.name}.crimson.tmp")
                            tmp.writeText(text)
                            if (!tmp.renameTo(file)) {
                                file.writeText(text)
                                tmp.delete()
                            }
                        }.onSuccess {
                            onSaved("Saved ${file.name}")
                        }.onFailure {
                            onSaved("Save failed: ${it.message}")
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
