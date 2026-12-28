package dev.crimsonfs.addons.storage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DuplicateFinderScreen(
    rootDir: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val scope = rememberCoroutineScope()
    var groups by remember(rootDir) { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var scanning by remember(rootDir) { mutableStateOf(true) }
    var checkedPaths by remember(rootDir) { mutableStateOf<Set<String>>(emptySet()) }
    var scanTick by remember { mutableStateOf(0) }

    BackHandler { onBack() }

    LaunchedEffect(rootDir, scanTick) {
        scanning = true
        groups = withContext(Dispatchers.IO) { DuplicateFinder.scan(File(rootDir)) { !isActive } }
        checkedPaths = emptySet()
        scanning = false
    }

    val totalReclaimable = remember(groups) { groups.sumOf { it.reclaimableBytes } }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Duplicate Finder", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    if (scanning) "Grouping by size, hashing collisions…" else "${groups.size} groups · ${FileOps.formatBytes(totalReclaimable)} reclaimable",
                    color = palette.muted,
                    fontSize = 11.5.sp,
                )
            }
        }

        if (scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), color = palette.accent)
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (!scanning && groups.isEmpty()) {
                item { Text("No exact duplicate files found in $rootDir.", color = palette.muted, fontSize = 13.sp) }
            }
            items(groups, key = { it.sha256 }) { group ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${group.files.size}× ${FileOps.formatBytes(group.sizeBytes)} · SHA-256 ${group.sha256.take(12)}…",
                            color = palette.accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        group.files.forEach { f ->
                            val isChecked = f.absolutePath in checkedPaths
                            val selectedInGroup = group.files.count { it.absolutePath in checkedPaths }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    checkedPaths = if (isChecked) {
                                        checkedPaths - f.absolutePath
                                    } else if (selectedInGroup + 1 >= group.files.size) {
                                        onMessage("Keeping at least 1 copy of every duplicate group.")
                                        checkedPaths
                                    } else {
                                        checkedPaths + f.absolutePath
                                    }
                                },
                            ) {
                                Checkbox(checked = isChecked, onCheckedChange = { want ->
                                    checkedPaths = if (!want) {
                                        checkedPaths - f.absolutePath
                                    } else if (selectedInGroup + 1 >= group.files.size) {
                                        onMessage("Keeping at least 1 copy of every duplicate group.")
                                        checkedPaths
                                    } else {
                                        checkedPaths + f.absolutePath
                                    }
                                })
                                Text(
                                    f.absolutePath.removePrefix(rootDir).trimStart('/'),
                                    color = palette.text,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (checkedPaths.isNotEmpty()) {
            Button(
                onClick = {
                    val toDelete = checkedPaths.toList()
                    scope.launch {
                        val deleted = withContext(Dispatchers.IO) {
                            toDelete.count { File(it).delete() }
                        }
                        onMessage("Deleted $deleted duplicate file(s)")
                        scanTick++
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = palette.onAccent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            ) {
                Text("Delete ${checkedPaths.size} selected duplicate(s)", fontWeight = FontWeight.Bold)
            }
        }
    }
}
