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
import dev.crimsonfs.core.BrowserPrefs
import dev.crimsonfs.core.BrowserPrefsStore
import dev.crimsonfs.ui.screens.ArchiveScreen
import dev.crimsonfs.ui.screens.FilesScreen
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
    THEMES("Themes"),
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
    val scrollMemory = remember { mutableMapOf<String, Pair<Int, Int>>() }

    var currentTab by remember { mutableStateOf(AppTab.FILES) }
    var currentDir by remember { mutableStateOf(internalRoot) }
    var openArchivePath by remember { mutableStateOf<String?>(null) }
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
                            AppTab.THEMES -> Icons.Outlined.Palette
                        }
                        val selected = currentTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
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
                when (currentTab) {
                    AppTab.FILES -> {
                        val arch = openArchivePath
                        if (arch != null) {
                            ArchiveScreen(
                                archivePath = arch,
                                onBack = { openArchivePath = null },
                                onStartTransfer = {
                                    openArchivePath = null
                                    currentTab = AppTab.TRANSFERS
                                },
                                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                            )
                        } else {
                            FilesScreen(
                                currentDir = currentDir,
                                internalRoot = internalRoot,
                                browserPrefs = browserPrefs,
                                scrollMemory = scrollMemory,
                                onNavigate = { currentDir = it },
                                onRequestExit = handleRootBack,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenArchive = { openArchivePath = it },
                                onOpenTransfers = { currentTab = AppTab.TRANSFERS },
                                onOpenThemes = { currentTab = AppTab.THEMES },
                                onEditTextFile = { editingFile = it },
                                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                            )
                        }
                    }
                    AppTab.TRANSFERS -> TransfersScreen()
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
