package dev.crimsonfs.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.crimsonfs.addons.AboutLicensesScreen
import dev.crimsonfs.addons.ToolsHubScreen
import dev.crimsonfs.addons.bedrock.PackStudioScreen
import dev.crimsonfs.addons.inspectors.ApkInspectorScreen
import dev.crimsonfs.addons.inspectors.ChecksumsScreen
import dev.crimsonfs.addons.inspectors.HexViewerScreen
import dev.crimsonfs.addons.inspectors.SqliteViewerScreen
import dev.crimsonfs.addons.media.AudioTagEditorScreen
import dev.crimsonfs.addons.media.TexturePreviewScreen
import dev.crimsonfs.addons.security.BiometricGateScreen
import dev.crimsonfs.addons.security.SecurityLockPrefs
import dev.crimsonfs.addons.security.SecurityLockScreen
import dev.crimsonfs.addons.security.SecurityLockStore
import dev.crimsonfs.addons.storage.DuplicateFinderScreen
import dev.crimsonfs.addons.storage.StorageAnalyzerScreen
import dev.crimsonfs.addons.trash.TrashScreen
import dev.crimsonfs.addons.vault.SnapshotVaultScreen
import dev.crimsonfs.addons.wifi.WifiServerScreen
import dev.crimsonfs.core.AppSettings
import dev.crimsonfs.core.AppSettingsStore
import dev.crimsonfs.core.BrowserPrefs
import dev.crimsonfs.core.BrowserPrefsStore
import dev.crimsonfs.ui.screens.ArchiveScreen
import dev.crimsonfs.ui.screens.FilesScreen
import dev.crimsonfs.ui.screens.SettingsScreen
import dev.crimsonfs.ui.screens.TextEditorDialog
import dev.crimsonfs.ui.screens.ThemesScreen
import dev.crimsonfs.ui.screens.TransfersScreen
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import dev.crimsonfs.ui.theme.ThemePrefs
import kotlinx.coroutines.launch
import java.io.File

private enum class AppTab(val label: String) {
    FILES("Files"),
    TRANSFERS("Transfers"),
    TOOLS("Tools"),
    THEMES("Themes"),
}

private sealed interface ActiveTool {
    data class PackStudio(val path: String) : ActiveTool
    data class Checksums(val path: String) : ActiveTool
    data class ApkInspector(val path: String) : ActiveTool
    data class SqliteViewer(val path: String) : ActiveTool
    data class HexViewer(val path: String) : ActiveTool
    data class AudioTags(val path: String) : ActiveTool
    data class TexturePreview(val path: String) : ActiveTool
    data class Vault(val pinPath: String? = null) : ActiveTool
    data object StorageAnalyzer : ActiveTool
    data object DuplicateFinder : ActiveTool
    data object Trash : ActiveTool
    data object SecurityLock : ActiveTool
    data object WifiServer : ActiveTool
    data object Licenses : ActiveTool
}

@Composable
fun CrimsonApp(themePrefs: ThemePrefs) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }

    val internalRoot = remember { Environment.getExternalStorageDirectory().absolutePath }
    val browserPrefs by BrowserPrefsStore.flow(context).collectAsState(initial = BrowserPrefs())
    val appSettings by AppSettingsStore.flow(context).collectAsState(initial = AppSettings())
    val securityPrefs by SecurityLockStore.flow(context).collectAsState(initial = SecurityLockPrefs())
    val scrollMemory = remember { mutableMapOf<String, Pair<Int, Int>>() }
    var unlockedFolders by remember { mutableStateOf<Set<String>>(emptySet()) }

    var currentTab by remember { mutableStateOf(AppTab.FILES) }
    var currentDir by remember { mutableStateOf(internalRoot) }
    var openArchivePath by remember { mutableStateOf<String?>(null) }
    var activeTool by remember { mutableStateOf<ActiveTool?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var editingFile by remember { mutableStateOf<File?>(null) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val bookmarks = remember(internalRoot) {
        listOf(
            "Internal Storage" to internalRoot,
            "Downloads" to "$internalRoot/Download",
            "Android / data" to "$internalRoot/Android/data",
            "Android / obb" to "$internalRoot/Android/obb",
            "Minecraft worlds" to "$internalRoot/games/com.mojang",
        )
    }

    // Return to Files tab on Back when on Transfers or Themes.
    BackHandler(enabled = !drawerState.isOpen && currentTab != AppTab.FILES) {
        currentTab = AppTab.FILES
    }

    val handleRootBack: () -> Unit = remember(context, scope, snackbar) {
        {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs < 2000L) {
                (context as? Activity)?.finish()
            } else {
                lastBackPressMs = now
                scope.launch { snackbar.showSnackbar("Press back again to exit") }
            }
            Unit
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = palette.surface,
                drawerContentColor = palette.text,
            ) {
                Text(
                    text = "Quick access",
                    fontWeight = FontWeight.Bold,
                    color = palette.muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
                bookmarks.forEach { (label, path) ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        selected = currentDir == path && currentTab == AppTab.FILES && openArchivePath == null,
                        onClick = {
                            currentDir = path
                            openArchivePath = null
                            currentTab = AppTab.FILES
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                    NavigationDrawerItem(
                        label = { Text("Grant All Files Access") },
                        selected = false,
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            )
                            context.startActivity(intent)
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        },
    ) {
        Scaffold(
            containerColor = palette.bg,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(
                    containerColor = palette.surface,
                    contentColor = palette.text,
                ) {
                    AppTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            AppTab.FILES -> Icons.Outlined.Folder
                            AppTab.TRANSFERS -> Icons.Outlined.Download
                            AppTab.TOOLS -> Icons.Outlined.Build
                            AppTab.THEMES -> Icons.Outlined.Palette
                        }
                        val selected = currentTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                showSettings = false
                                activeTool = null
                                if (tab != AppTab.FILES) openArchivePath = null
                                currentTab = tab
                            },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = palette.accent,
                                selectedTextColor = palette.accent,
                                indicatorColor = palette.accentSoft,
                                unselectedIconColor = palette.muted,
                                unselectedTextColor = palette.muted,
                            ),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                val tool = activeTool
                if (showSettings && tool == null) {
                    SettingsScreen(
                        internalRoot = internalRoot,
                        themePrefs = themePrefs,
                        browserPrefs = browserPrefs,
                        appSettings = appSettings,
                        onBack = { showSettings = false },
                        onOpenThemes = { showSettings = false; currentTab = AppTab.THEMES },
                        onOpenTrash = { activeTool = ActiveTool.Trash },
                        onOpenLockedFolders = { activeTool = ActiveTool.SecurityLock },
                        onOpenLicenses = { activeTool = ActiveTool.Licenses },
                        onOpenToolbox = { showSettings = false; currentTab = AppTab.TOOLS },
                        onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                    )
                } else if (tool != null) {
                    val closeTool: () -> Unit = { activeTool = null }
                    val openSettingsFromTool: () -> Unit = { activeTool = null; showSettings = true }
                    val showMsg: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) }; Unit }
                    when (tool) {
                        is ActiveTool.PackStudio -> PackStudioScreen(tool.path, closeTool, showMsg)
                        is ActiveTool.Checksums -> ChecksumsScreen(tool.path, closeTool, showMsg)
                        is ActiveTool.ApkInspector -> ApkInspectorScreen(tool.path, closeTool)
                        is ActiveTool.SqliteViewer -> SqliteViewerScreen(tool.path, closeTool)
                        is ActiveTool.HexViewer -> HexViewerScreen(tool.path, closeTool)
                        is ActiveTool.AudioTags -> AudioTagEditorScreen(tool.path, closeTool, showMsg)
                        is ActiveTool.TexturePreview -> TexturePreviewScreen(tool.path, closeTool, showMsg)
                        is ActiveTool.Vault -> SnapshotVaultScreen(internalRoot, tool.pinPath, closeTool, showMsg)
                        ActiveTool.StorageAnalyzer -> StorageAnalyzerScreen(currentDir, closeTool)
                        ActiveTool.DuplicateFinder -> DuplicateFinderScreen(currentDir, closeTool, showMsg)
                        ActiveTool.Trash -> TrashScreen(internalRoot, closeTool, openSettingsFromTool, showMsg)
                        ActiveTool.SecurityLock -> SecurityLockScreen(internalRoot, closeTool, openSettingsFromTool, showMsg)
                        ActiveTool.WifiServer -> WifiServerScreen(internalRoot, closeTool)
                        ActiveTool.Licenses -> AboutLicensesScreen(closeTool)
                    }
                } else when (currentTab) {
                    AppTab.FILES -> {
                        val arch = openArchivePath
                        val folderNeedsUnlock = securityPrefs.lockedFolders.any { locked ->
                            (currentDir == locked || currentDir.startsWith("$locked/")) && locked !in unlockedFolders
                        }
                        if (folderNeedsUnlock) {
                            val matchLocked = securityPrefs.lockedFolders.first { locked ->
                                currentDir == locked || currentDir.startsWith("$locked/")
                            }
                            BiometricGateScreen(
                                title = "Locked folder",
                                subtitle = File(matchLocked).name,
                                onUnlocked = { unlockedFolders = unlockedFolders + matchLocked },
                            )
                        } else if (arch != null) {
                            ArchiveScreen(
                                archivePath = arch,
                                defaultExtractConflict = appSettings.defaultConflictPolicy.toExtractPolicy(),
                                onBack = { openArchivePath = null },
                                onStartTransfer = {
                                    openArchivePath = null
                                    currentTab = AppTab.TRANSFERS
                                },
                                onOpenPackStudio = { path -> activeTool = ActiveTool.PackStudio(path) },
                                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                            )
                        } else {
                            FilesScreen(
                                currentDir = currentDir,
                                internalRoot = internalRoot,
                                browserPrefs = browserPrefs,
                                appSettings = appSettings,
                                scrollMemory = scrollMemory,
                                onNavigate = { currentDir = it },
                                onRequestExit = handleRootBack,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenArchive = { openArchivePath = it },
                                onOpenTransfers = { currentTab = AppTab.TRANSFERS },
                                onOpenThemes = { currentTab = AppTab.THEMES },
                                onOpenSettings = { showSettings = true },
                                onEditTextFile = { editingFile = it },
                                onOpenPackStudio = { path -> activeTool = ActiveTool.PackStudio(path) },
                                onOpenChecksums = { path -> activeTool = ActiveTool.Checksums(path) },
                                onOpenApkInspector = { path -> activeTool = ActiveTool.ApkInspector(path) },
                                onOpenSqliteViewer = { path -> activeTool = ActiveTool.SqliteViewer(path) },
                                onOpenHexViewer = { path -> activeTool = ActiveTool.HexViewer(path) },
                                onOpenAudioTags = { path -> activeTool = ActiveTool.AudioTags(path) },
                                onOpenTexturePreview = { path -> activeTool = ActiveTool.TexturePreview(path) },
                                onOpenSnapshotVault = { path -> activeTool = ActiveTool.Vault(path) },
                                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                            )
                        }
                    }
                    AppTab.TRANSFERS -> TransfersScreen()
                    AppTab.TOOLS -> ToolsHubScreen(
                        onOpenVault = { activeTool = ActiveTool.Vault(null) },
                        onOpenStorageAnalyzer = { activeTool = ActiveTool.StorageAnalyzer },
                        onOpenDuplicateFinder = { activeTool = ActiveTool.DuplicateFinder },
                        onOpenTrash = { activeTool = ActiveTool.Trash },
                        onOpenSecurityLock = { activeTool = ActiveTool.SecurityLock },
                        onOpenWifiServer = { activeTool = ActiveTool.WifiServer },
                        onOpenLicenses = { activeTool = ActiveTool.Licenses },
                        onOpenBatchInfo = { msg -> scope.launch { snackbar.showSnackbar(msg) }; Unit },
                    )
                    AppTab.THEMES -> ThemesScreen(themePrefs = themePrefs)
                }
            }
        }
    }

    editingFile?.let { file ->
        TextEditorDialog(
            file = file,
            onDismiss = { editingFile = null },
            onSaved = { msg ->
                editingFile = null
                scope.launch { snackbar.showSnackbar(msg) }
            },
        )
    }

    // Registered AFTER ModalNavigationDrawer content so an open drawer consumes Back
    // before FilesScreen / ArchiveScreen BackHandlers.
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
}
