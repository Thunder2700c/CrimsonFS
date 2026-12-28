package dev.crimsonfs.addons.security

import androidx.activity.compose.BackHandler
import androidx.biometric.AuthenticationRequest.Biometric.Fallback.DeviceCredential
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import kotlinx.coroutines.launch

@Composable
fun BiometricGateScreen(
    title: String = "Unlock CrimsonFS",
    subtitle: String = "Verify with biometric or device PIN",
    onUnlocked: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val authLauncher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> {
                errorMsg = null
                onUnlocked()
            }
            is AuthenticationResult.Error -> {
                errorMsg = result.errorMessage.toString()
            }
            is AuthenticationResult.CustomFallbackSelected -> {}
        }
    }

    val request = remember(title, subtitle) {
        biometricRequest(
            title = title,
            authFallbacks = arrayOf(DeviceCredential),
        ) {
            setSubtitle(subtitle)
            setIsConfirmationRequired(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.bg), contentAlignment = Alignment.Center) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().padding(28.dp),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = palette.accent)
                Text(title, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(subtitle, color = palette.muted, fontSize = 13.sp)
                errorMsg?.let { Text(it, color = palette.danger, fontSize = 12.sp) }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { authLauncher.launch(request) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Unlock", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
fun SecurityLockScreen(
    internalRoot: String,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by SecurityLockStore.flow(context).collectAsState(initial = SecurityLockPrefs())
    var addPath by remember { mutableStateOf("$internalRoot/Documents") }

    val authLauncher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> {
                scope.launch { SecurityLockStore.setAppLock(context, !prefs.appLockEnabled) }
            }
            is AuthenticationResult.Error -> onMessage(result.errorMessage.toString())
            is AuthenticationResult.CustomFallbackSelected -> {}
        }
    }

    BackHandler { onBack() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Text("Biometric / PIN Lock", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.warning),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Honest security note: OS-level app/folder locking gates access inside CrimsonFS only — it does not encrypt shared storage against other apps with storage permission. Use AES-256 ZIP for file encryption.",
                        color = palette.muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            item {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Lock CrimsonFS on launch", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Require fingerprint, face, or device PIN", color = palette.muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = prefs.appLockEnabled,
                            onCheckedChange = {
                                val req = biometricRequest(
                                    title = "Confirm identity",
                                    authFallbacks = arrayOf(DeviceCredential),
                                ) { setIsConfirmationRequired(false) }
                                authLauncher.launch(req)
                            },
                        )
                    }
                }
            }
            item {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pin a folder to lock inside CrimsonFS", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        OutlinedTextField(addPath, { addPath = it }, label = { Text("Folder path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(
                            onClick = {
                                val clean = addPath.trim()
                                if (clean.isNotEmpty()) {
                                    scope.launch { SecurityLockStore.toggleLockedFolder(context, clean) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Toggle lock on folder", color = palette.accent) }
                    }
                }
            }
            items(prefs.lockedFolders.sorted()) { path ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(path, color = palette.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { scope.launch { SecurityLockStore.toggleLockedFolder(context, path) } }) {
                            Text("Unlock", color = palette.danger)
                        }
                    }
                }
            }
        }
    }
}
