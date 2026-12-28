package dev.crimsonfs.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.AuthenticationRequest.Biometric.Fallback.DeviceCredential
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.compose.rememberAuthenticationLauncher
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.crimsonfs.BuildConfig
import dev.crimsonfs.addons.security.SecurityLockPrefs
import dev.crimsonfs.addons.security.SecurityLockStore
import dev.crimsonfs.addons.trash.TrashManager
import dev.crimsonfs.addons.zip4j.SplitPartPreset
import dev.crimsonfs.core.AppSettings
import dev.crimsonfs.core.AppSettingsStore
import dev.crimsonfs.core.BrowserPrefs
import dev.crimsonfs.core.BrowserPrefsStore
import dev.crimsonfs.core.DefaultConflictPolicy
import dev.crimsonfs.core.FileOps
import dev.crimsonfs.core.OnboardingStore
import dev.crimsonfs.core.OutputFormat
import dev.crimsonfs.core.ViewMode
import dev.crimsonfs.storage.SafStorageProvider
import dev.crimsonfs.storage.ShizukuStorageProvider
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import dev.crimsonfs.ui.theme.ThemePrefs
import dev.crimsonfs.ui.theme.ThemeRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dedicated app-wide Settings screen (kept strictly separate from the Toolbox hub).
 * Every toggle persists in DataStore and drives live app behavior.
 */
@Composable
fun SettingsScreen(
    internalRoot: String,
    themePrefs: ThemePrefs,
    browserPrefs: BrowserPrefs,
    appSettings: AppSettings,
    onBack: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenLockedFolders: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenToolbox: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val safProvider = remember(context) { SafStorageProvider(context) }
    val shizukuProvider = remember { ShizukuStorageProvider() }
    val trashEnabled by TrashManager.enabledFlow(context).collectAsState(initial = false)
    val securityPrefs by SecurityLockStore.flow(context).collectAsState(initial = SecurityLockPrefs())

    var trashCount by remember { mutableIntStateOf(0) }
    var trashBytes by remember { mutableLongStateOf(0L) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var storageGranted by remember { mutableStateOf(hasAllFilesAccess(context)) }
    var notifGranted by remember { mutableStateOf(hasNotificationsEnabled(context)) }
    var shizukuStatus by remember { mutableStateOf(shizukuProvider.checkStatus()) }
    var safUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val refreshStatuses: () -> Unit = remember(context, safProvider, shizukuProvider) {
        {
            storageGranted = hasAllFilesAccess(context)
            notifGranted = hasNotificationsEnabled(context)
            shizukuStatus = shizukuProvider.checkStatus()
            safUris = safProvider.persistedTreeUris()
            Unit
        }
    }

    LaunchedEffect(Unit) {
        refreshStatuses()
        val (cnt, bytes) = withContext(Dispatchers.IO) {
            val list = TrashManager.list(internalRoot)
            list.size to list.sumOf { it.sizeBytes }
        }
        trashCount = cnt
        trashBytes = bytes
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshStatuses()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching { safProvider.persistTreePermission(uri) }
                .onSuccess {
                    safUris = safProvider.persistedTreeUris()
                    onMessage("Added SAF folder access")
                }
                .onFailure { onMessage(it.message ?: "Could not persist SAF folder permission.") }
        }
    }

    val lockAuthLauncher = rememberAuthenticationLauncher { result ->
        when (result) {
            is AuthenticationResult.Success -> {
                scope.launch { SecurityLockStore.setAppLock(context, !securityPrefs.appLockEnabled) }
            }
            is AuthenticationResult.Error -> onMessage(result.errString.toString())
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
            Text("Settings", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. Appearance & Layout
            item(key = "sec_appearance") {
                val activeThemeLabel = if (themePrefs.themeId == ThemeRegistry.SYSTEM_FOLLOW) {
                    "Follow system"
                } else {
                    ThemeRegistry.all.firstOrNull { it.id == themePrefs.themeId }?.displayName ?: "Crimson Dark"
                }
                SettingsCard("Appearance & Layout") {
                    SettingsNavRow(Icons.Outlined.Palette, "Theme", activeThemeLabel, onOpenThemes)
                    HorizontalDivider(color = palette.border)
                    SettingsChipRow(
                        title = "Default view mode",
                        options = listOf("List" to false, "2-Col Bento" to true),
                        selected = browserPrefs.viewMode == ViewMode.BENTO,
                        onSelect = { isBento ->
                            scope.launch {
                                val next = if (isBento) ViewMode.BENTO
                                else if (appSettings.listCompact) ViewMode.COMPACT else ViewMode.LIST
                                BrowserPrefsStore.setViewMode(context, next)
                            }
                        },
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsChipRow(
                        title = "Row density",
                        options = listOf("Compact" to true, "Comfortable" to false),
                        selected = appSettings.listCompact,
                        onSelect = { compact ->
                            scope.launch {
                                AppSettingsStore.setListCompact(context, compact)
                                if (browserPrefs.viewMode != ViewMode.BENTO) {
                                    BrowserPrefsStore.setViewMode(context, if (compact) ViewMode.COMPACT else ViewMode.LIST)
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsSwitchRow(
                        title = "Show hidden files",
                        subtitle = "Display dotfiles starting with '.'",
                        checked = browserPrefs.showHidden,
                        onCheckedChange = { show -> scope.launch { BrowserPrefsStore.setShowHidden(context, show) } },
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsSwitchRow(
                        title = "Show storage card in subfolders",
                        subtitle = "Off keeps maximum file rows visible",
                        checked = appSettings.showStorageCardInSubfolders,
                        onCheckedChange = { show -> scope.launch { AppSettingsStore.setShowStorageCardInSubfolders(context, show) } },
                    )
                }
            }

            // 2. Files & Recycle Bin
            item(key = "sec_files") {
                SettingsCard("Files & Recycle Bin") {
                    SettingsSwitchRow(
                        title = "Recycle Bin (Trash)",
                        subtitle = if (trashEnabled) "$trashCount item(s) · ${FileOps.formatBytes(trashBytes)} in .crimsonfs_trash"
                        else "Off — deletes are permanent",
                        checked = trashEnabled,
                        onCheckedChange = { en -> scope.launch { TrashManager.setEnabled(context, en) } },
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(Icons.Outlined.DeleteOutline, "Open Recycle Bin", "$trashCount items", onOpenTrash)
                    HorizontalDivider(color = palette.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = trashCount > 0) { confirmEmptyTrash = true }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Empty Recycle Bin",
                            color = if (trashCount > 0) palette.danger else palette.muted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Text(FileOps.formatBytes(trashBytes), color = palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    HorizontalDivider(color = palette.border)
                    SettingsChipRow(
                        title = "Default conflict policy",
                        options = DefaultConflictPolicy.entries.map {
                            val short = if (it == DefaultConflictPolicy.RENAME) "Rename" else it.label
                            short to it
                        },
                        selected = appSettings.defaultConflictPolicy,
                        onSelect = { pol -> scope.launch { AppSettingsStore.setDefaultConflictPolicy(context, pol) } },
                    )
                    Text(
                        "Copy/Move obeys Ask interactively; streaming extract uses Overwrite when set to Ask.",
                        color = palette.muted,
                        fontSize = 11.sp,
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsSwitchRow(
                        title = "Confirm permanent delete",
                        subtitle = "Ask before deleting permanently when Trash is off",
                        checked = appSettings.confirmPermanentDelete,
                        onCheckedChange = { c -> scope.launch { AppSettingsStore.setConfirmPermanentDelete(context, c) } },
                    )
                }
            }

            // 3. Archives
            item(key = "sec_archives") {
                SettingsCard("Archives") {
                    SettingsChipRow(
                        title = "Default format",
                        options = listOf(
                            "ZIP" to OutputFormat.ZIP,
                            "TAR" to OutputFormat.TAR,
                            "TAR.GZ" to OutputFormat.TAR_GZ,
                            "TAR.ZST" to OutputFormat.TAR_ZST,
                        ),
                        selected = appSettings.defaultArchiveFormat,
                        onSelect = { fmt -> scope.launch { AppSettingsStore.setDefaultArchiveFormat(context, fmt) } },
                    )
                    HorizontalDivider(color = palette.border)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default encryption", color = palette.text, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            Text("Always uses AES-256 when a password is set (never ZipCrypto)", color = palette.muted, fontSize = 11.5.sp)
                        }
                        Text("AES-256", color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    HorizontalDivider(color = palette.border)
                    SettingsChipRow(
                        title = "Default split size",
                        options = SplitPartPreset.entries.map {
                            val short = when (it) {
                                SplitPartPreset.NONE -> "Off"
                                SplitPartPreset.MB_100 -> "100 MB"
                                SplitPartPreset.MB_500 -> "500 MB"
                                SplitPartPreset.GB_1 -> "1 GB"
                                SplitPartPreset.FAT32_SAFE -> "4 GB-1"
                            }
                            short to it
                        },
                        selected = appSettings.defaultSplitPreset,
                        onSelect = { preset -> scope.launch { AppSettingsStore.setDefaultSplitPreset(context, preset) } },
                    )
                }
            }

            // 4. Storage & Permissions
            item(key = "sec_storage") {
                SettingsCard("Storage & Permissions") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Standard storage", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(if (storageGranted) "All Files Access granted" else "Permission needed for shared storage", color = if (storageGranted) palette.success else palette.warning, fontSize = 12.sp)
                        }
                        if (!storageGranted) {
                            OutlinedButton(onClick = { openAllFilesSettings(context) }) {
                                Text("Grant", color = palette.accent)
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SAF persisted folders", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("${safUris.size} folder(s) granted via OpenDocumentTree", color = palette.muted, fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { safTreeLauncher.launch(null) }) {
                            Text("Add", color = palette.accent)
                        }
                    }
                    safUris.forEach { uri ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(uri.lastPathSegment ?: uri.toString(), color = palette.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = {
                                safProvider.revokeTreePermission(uri)
                                safUris = safProvider.persistedTreeUris()
                            }) { Text("Revoke", color = palette.danger, fontSize = 11.5.sp) }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    val shizukuText = when (shizukuStatus) {
                        ShizukuStorageProvider.Status.READY -> "Binder ready & granted (UserService AIDL deferred)"
                        ShizukuStorageProvider.Status.PERMISSION_REQUIRED -> "Running — tap Grant for permission"
                        ShizukuStorageProvider.Status.NOT_RUNNING -> "Shizuku service not running"
                        ShizukuStorageProvider.Status.UNSUPPORTED -> "Shizuku v11+ required"
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Shizuku backend", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(shizukuText, color = palette.muted, fontSize = 11.5.sp)
                        }
                        if (shizukuStatus == ShizukuStorageProvider.Status.PERMISSION_REQUIRED) {
                            OutlinedButton(onClick = { shizukuProvider.requestPermission() }) { Text("Grant", color = palette.accent) }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notifications", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(if (notifGranted) "Enabled for transfer progress" else "Disabled (optional)", color = if (notifGranted) palette.success else palette.muted, fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(intent) }
                        }) { Text("Settings", color = palette.text) }
                    }
                }
            }

            // 5. Security & Privacy
            item(key = "sec_security") {
                SettingsCard("Security & Privacy") {
                    SettingsSwitchRow(
                        title = "App Lock (Biometric / PIN)",
                        subtitle = "Require device unlock when opening CrimsonFS",
                        checked = securityPrefs.appLockEnabled,
                        onCheckedChange = {
                            val req = biometricRequest(
                                title = "Confirm identity",
                                authFallbacks = arrayOf(DeviceCredential),
                            ) { setIsConfirmationRequired(false) }
                            lockAuthLauncher.launch(req)
                        },
                    )
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(
                        Icons.Outlined.Lock,
                        "Locked folders",
                        "${securityPrefs.lockedFolders.size} pinned",
                        onOpenLockedFolders,
                    )
                    Text(
                        "Honest note: folder/app locking gates access inside CrimsonFS only — not external apps browsing shared storage.",
                        color = palette.muted,
                        fontSize = 11.sp,
                    )
                }
            }

            // 6. About & Maintenance
            item(key = "sec_about") {
                SettingsCard("About & Maintenance") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("CrimsonFS v${BuildConfig.VERSION_NAME}", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Text(
                            "versionCode ${BuildConfig.VERSION_CODE} · arm64-v8a · ${BuildConfig.APPLICATION_ID}",
                            color = palette.muted,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(Icons.Outlined.Info, "GitHub repository", "Thunder2700c/CrimsonFS") {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Thunder2700c/CrimsonFS"))
                        runCatching { context.startActivity(intent) }
                            .onFailure { onMessage("Could not open browser.") }
                    }
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(Icons.Outlined.Info, "Open-Source Licenses", "MIT, BSD, Apache-2.0, LGPL-2.1+", onOpenLicenses)
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(Icons.Outlined.Refresh, "Replay Onboarding Wizard", "Show first-run setup again") {
                        scope.launch { OnboardingStore.reset(context) }
                    }
                    HorizontalDivider(color = palette.border)
                    SettingsNavRow(Icons.Outlined.Build, "Open Toolbox", "Utilities & inspectors", onOpenToolbox)
                }
            }
        }
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            containerColor = palette.surface,
            title = { Text("Empty Recycle Bin?", color = palette.text) },
            text = { Text("Permanently deletes $trashCount item(s) (${FileOps.formatBytes(trashBytes)}). This cannot be undone.", color = palette.muted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmptyTrash = false
                    scope.launch {
                        withContext(Dispatchers.IO) { TrashManager.emptyTrash(internalRoot) }
                        trashCount = 0
                        trashBytes = 0L
                        onMessage("Recycle Bin emptied")
                    }
                }) { Text("Empty", color = palette.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmEmptyTrash = false }) { Text("Cancel", color = palette.muted) } },
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalCrimsonPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { content() }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.text, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = palette.muted, fontSize = 11.5.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.text, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = palette.muted, fontSize = 11.5.sp)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = palette.muted)
    }
}

@Composable
private fun <T> SettingsChipRow(
    title: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Text(title, color = palette.text, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (label, value) ->
                val active = value == selected
                Surface(
                    color = if (active) palette.accentSoft else palette.bg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (active) palette.accent else palette.border),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onSelect(value) },
                ) {
                    Text(
                        label,
                        color = if (active) palette.accent else palette.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

private fun hasAllFilesAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

private fun hasNotificationsEnabled(context: Context): Boolean {
    val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        enabled
    }
}

private fun openAllFilesSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val perApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(perApp) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
    } else {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(intent) }
    }
}
