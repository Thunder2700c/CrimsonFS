package dev.crimsonfs.addons.inspectors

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ApkInspectorScreen(
    filePath: String,
    onBack: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val file = remember(filePath) { File(filePath) }
    var report by remember(filePath) { mutableStateOf<ApkReport?>(null) }
    var error by remember(filePath) { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(filePath) {
        val res = withContext(Dispatchers.IO) { ApkInspector.inspect(context, file) }
        res.onSuccess { report = it }.onFailure { error = it.message ?: "Inspection failed." }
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
                Text("APK Inspector", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(file.name, color = palette.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (report == null && error == null) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent) }
            }
            error?.let {
                item { Text(it, color = palette.danger, fontSize = 13.sp) }
            }
            report?.let { r ->
                item {
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(r.packageName, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
                            Text("Version: ${r.versionName} (code ${r.versionCode})", color = palette.muted, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                            Text("SDK: min ${r.minSdk} · target ${r.targetSdk}", color = palette.muted, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                            Text("ABIs: ${if (r.nativeAbis.isEmpty()) "None (pure JVM)" else r.nativeAbis.joinToString(", ")}", color = palette.muted, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                            r.bundleNote?.let {
                                Spacer(Modifier.height(4.dp))
                                Text(it, color = palette.accent, fontSize = 12.sp)
                            }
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
                            Text("Signing Cert SHA-256", color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(r.certSha256, color = palette.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    Text("Permissions (${r.permissions.size})", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                items(r.permissions) { perm ->
                    Surface(
                        color = palette.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.5.dp, palette.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(perm, color = palette.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }
    }
}
