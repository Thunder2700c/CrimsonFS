package dev.crimsonfs.addons.zip4j

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

@Composable
fun EncryptedSplitZipDialog(
    defaultName: String,
    defaultSplitPreset: SplitPartPreset = SplitPartPreset.NONE,
    onDismiss: () -> Unit,
    onConfirm: (baseName: String, password: CharArray?, splitBytes: Long?) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    var baseName by remember { mutableStateOf(defaultName) }
    var password by remember { mutableStateOf("") }
    var selectedSplit by remember(defaultSplitPreset) { mutableStateOf(defaultSplitPreset) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("Encrypted / Split ZIP (AES-256)", color = palette.text, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it },
                    label = { Text("Archive name (.zip added)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("AES-256 password (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Uses AES-256 encryption when password is set (never ZipCrypto).",
                    color = palette.muted,
                    fontSize = 11.5.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text("Split size", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                SplitPartPreset.entries.forEach { preset ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selectedSplit = preset },
                    ) {
                        RadioButton(selected = selectedSplit == preset, onClick = { selectedSplit = preset })
                        Text(preset.label, color = palette.text, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = baseName.trim().ifEmpty { "archive" }
                val pw = password.takeIf { it.isNotEmpty() }?.toCharArray()
                onConfirm(clean, pw, selectedSplit.bytes)
            }) {
                Text("Create", color = palette.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.muted) }
        },
    )
}

@Composable
fun ArchivePasswordDialog(
    archiveName: String,
    errorText: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("Password required", color = palette.text, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("'$archiveName' is encrypted. Enter its password to extract.", color = palette.muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorText.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(errorText, color = palette.danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty(),
                onClick = { onSubmit(password.toCharArray()) },
            ) {
                Text("Unlock & Extract", color = palette.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.muted) }
        },
    )
}
