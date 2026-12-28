package dev.crimsonfs.addons.bedrock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PackStudioScreen(
    targetPath: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val scope = rememberCoroutineScope()
    val target = remember(targetPath) { File(targetPath) }

    var rawManifest by remember(targetPath) { mutableStateOf<String?>(null) }
    var availablePaths by remember(targetPath) { mutableStateOf<Set<String>?>(null) }
    var report by remember(targetPath) { mutableStateOf<ManifestReport?>(null) }
    var loadError by remember(targetPath) { mutableStateOf<String?>(null) }
    var bumpPatch by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(targetPath) {
        val loaded = withContext(Dispatchers.IO) { PackStudioFiles.loadManifest(target) }
        loaded.onSuccess { (json, paths) ->
            rawManifest = json
            availablePaths = paths
            report = BedrockManifestValidator.validate(json, paths)
            loadError = null
        }.onFailure { err ->
            loadError = err.message ?: "Could not load manifest.json."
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
                Text("Pack Studio", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(target.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            loadError?.let { err ->
                item {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.danger),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(err, color = palette.danger, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                    }
                }
            }

            report?.let { rep ->
                item {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (rep.isValid) palette.success else palette.danger),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (rep.isValid) "Manifest valid" else "Issues detected (${rep.issues.size})",
                                color = if (rep.isValid) palette.success else palette.danger,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                            Text("Name: ${rep.packName ?: "(unnamed)"}", color = palette.text, fontSize = 13.sp)
                            Text(
                                "format_version=${rep.formatVersion ?: "?"} · version=${rep.headerVersion ?: "?"} · modules=${rep.moduleCount} · deps=${rep.dependencyCount}",
                                color = palette.muted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                "header.uuid: ${rep.headerUuid ?: "(missing)"}",
                                color = palette.muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                item {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Quick Repair & Repack", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Generates fresh UUIDv4s for header + modules, rewires matching internal dependencies, and writes back atomically.",
                                color = palette.muted,
                                fontSize = 12.sp,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { bumpPatch = !bumpPatch },
                            ) {
                                Checkbox(checked = bumpPatch, onCheckedChange = { bumpPatch = it })
                                Text("Bump patch version ([x, y, z+1])", color = palette.text, fontSize = 13.sp)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !busy && rawManifest != null,
                                    onClick = {
                                        val src = rawManifest ?: return@Button
                                        busy = true
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                val (updated, _) = BedrockManifestValidator.regenerateUuidsAndBump(src, bumpPatch)
                                                PackStudioFiles.saveManifestAndRepack(target, updated).map { msg -> updated to msg }
                                            }
                                            result.onSuccess { (updated, msg) ->
                                                rawManifest = updated
                                                report = BedrockManifestValidator.validate(updated, availablePaths)
                                                onMessage(msg)
                                            }.onFailure { err ->
                                                onMessage(err.message ?: "Repack failed.")
                                            }
                                            busy = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (busy) "Working…" else "Regenerate UUIDs", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            val loaded = withContext(Dispatchers.IO) { PackStudioFiles.loadManifest(target) }
                                            loaded.onSuccess { (json, paths) ->
                                                rawManifest = json
                                                availablePaths = paths
                                                report = BedrockManifestValidator.validate(json, paths)
                                                onMessage("Re-validated manifest.json")
                                            }.onFailure { onMessage(it.message ?: "Reload failed.") }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Re-check", color = palette.text)
                                }
                            }
                        }
                    }
                }

                if (rep.issues.isNotEmpty()) {
                    items(rep.issues) { issue ->
                        val col = if (issue.severity == IssueSeverity.ERROR) palette.danger else palette.warning
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, col),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row {
                                    Text(issue.severity.name, color = col, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(issue.field, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(issue.message, color = palette.muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
