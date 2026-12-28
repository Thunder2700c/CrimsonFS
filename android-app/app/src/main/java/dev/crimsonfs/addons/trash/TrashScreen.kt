package dev.crimsonfs.addons.trash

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

@Composable
fun TrashScreen(
    internalRoot: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by TrashManager.enabledFlow(context).collectAsState(initial = false)
    var items by remember { mutableStateOf<List<TrashItem>>(emptyList()) }

    BackHandler { onBack() }

    suspend fun reload() {
        items = withContext(Dispatchers.IO) { TrashManager.list(internalRoot) }
    }

    LaunchedEffect(internalRoot) { reload() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Text("Recycle Bin", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { TrashManager.emptyTrash(internalRoot) }
                        reload()
                        onMessage("Trash emptied")
                    }
                }) { Text("Empty", color = palette.danger, fontWeight = FontWeight.Bold) }
            }
        }

        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (enabled) "Recycle Bin is ON" else "Recycle Bin is OFF",
                        color = palette.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    )
                    Text("Stores deleted items inside .crimsonfs_trash for one-tap restore.", color = palette.muted, fontSize = 11.5.sp)
                }
                OutlinedButton(onClick = onOpenSettings) {
                    Text("Settings", color = palette.accent, fontSize = 12.sp)
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (items.isEmpty()) {
                item { Text("Recycle Bin is empty.", color = palette.muted, fontSize = 13.sp) }
            }
            items(items, key = { it.id }) { ti ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(ti.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${FileOps.formatBytes(ti.sizeBytes)} · from ${ti.originalPath}", color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { TrashManager.restore(internalRoot, ti) }
                                        reload()
                                        res.onSuccess { onMessage("Restored $it") }
                                            .onFailure { onMessage(it.message ?: "Restore failed.") }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Restore", color = palette.accent) }
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { TrashManager.deleteForever(internalRoot, ti) }
                                        reload()
                                    }
                                },
                            ) { Text("Delete", color = palette.danger) }
                        }
                    }
                }
            }
        }
    }
}
