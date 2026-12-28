package dev.crimsonfs.addons.wifi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

@Composable
fun WifiServerScreen(
    rootDir: String,
    onBack: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val state by LocalWifiServerService.state.collectAsState()
    var usePin by remember { mutableStateOf(true) }

    BackHandler { onBack() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Text("Local Wi-Fi HTTP Server", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (state.running) palette.success else palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(state.statusText, color = if (state.running) palette.success else palette.muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (state.running) {
                        Text(state.url, color = palette.text, fontFamily = FontFamily.Monospace, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        state.pin?.let {
                            Text("PIN: $it", color = palette.accent, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("Binds strictly to local Wi-Fi IPv4 only. Never starts at boot.", color = palette.muted, fontSize = 11.5.sp)
                }
            }

            if (!state.running) {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Require random 6-digit PIN", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text("Recommended on shared networks", color = palette.muted, fontSize = 11.5.sp)
                        }
                        Switch(checked = usePin, onCheckedChange = { usePin = it })
                    }
                }
            }

            Button(
                onClick = {
                    if (state.running) LocalWifiServerService.stop(context)
                    else LocalWifiServerService.start(context, rootDir, usePin)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.running) palette.danger else palette.accent,
                    contentColor = palette.onAccent,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.running) "Stop Server" else "Start Wi-Fi Server", fontWeight = FontWeight.Bold)
            }
        }
    }
}
