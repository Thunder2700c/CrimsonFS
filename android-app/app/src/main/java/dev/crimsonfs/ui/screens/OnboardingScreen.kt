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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.crimsonfs.R
import dev.crimsonfs.core.OnboardingStore
import dev.crimsonfs.ui.theme.CrimsonThemePalette
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import dev.crimsonfs.ui.theme.ThemePrefs
import dev.crimsonfs.ui.theme.ThemeRegistry
import dev.crimsonfs.ui.theme.ThemeStore
import kotlinx.coroutines.launch

private const val TOTAL_STEPS = 4
private const val STEP_INTRO = 0
private const val STEP_THEME = 1
private const val STEP_TERMS = 2
private const val STEP_PERMISSIONS = 3

/**
 * Switch-emulator-style first-run setup wizard:
 * 1. Getting Started (introduction)
 * 2. Theme Selector (live preview across all 10 palettes + Follow System)
 * 3. Terms & Conditions (must check agreement to advance)
 * 4. Permissions (Storage required to unlock Skip; enabling optional Notifications swaps Skip -> Continue)
 */
@Composable
fun OnboardingScreen(
    themePrefs: ThemePrefs,
    onComplete: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var step by remember { mutableIntStateOf(STEP_INTRO) }
    var termsAccepted by remember { mutableStateOf(false) }
    var notifPromptedOnce by remember { mutableStateOf(false) }
    var storageGranted by remember { mutableStateOf(hasStoragePermission(context)) }
    var notifGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    // Re-check permissions immediately when returning from Android Settings.
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                storageGranted = hasStoragePermission(context)
                notifGranted = hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        storageGranted = hasStoragePermission(context)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        notifGranted = hasNotificationPermission(context)
    }

    val requestStorage: () -> Unit = remember(context, legacyStorageLauncher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val perApp = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                )
                val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                runCatching { context.startActivity(perApp) }
                    .onFailure { runCatching { context.startActivity(fallback) } }
            } else {
                legacyStorageLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ),
                )
            }
            Unit
        }
    }

    val requestNotifications: () -> Unit = remember(context, notifLauncher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifPromptedOnce) {
                notifPromptedOnce = true
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                runCatching { context.startActivity(intent) }
            }
            Unit
        }
    }

    val finishSetup: () -> Unit = remember(context, scope, termsAccepted, onComplete) {
        {
            scope.launch {
                OnboardingStore.complete(context, termsAccepted = termsAccepted)
                onComplete()
            }
            Unit
        }
    }

    BackHandler(enabled = step > STEP_INTRO) {
        step -= 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .safeDrawingPadding(),
    ) {
        // Top stepper bar (Switch-emulator style progress indicator)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (i in 0 until TOTAL_STEPS) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (i <= step) palette.accent else palette.surfaceRaised),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "${step + 1}/$TOTAL_STEPS",
                color = palette.muted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Main step body
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "onboarding_step",
        ) { current ->
            when (current) {
                STEP_INTRO -> IntroStep()
                STEP_THEME -> ThemeStep(themePrefs = themePrefs)
                STEP_TERMS -> TermsStep(
                    accepted = termsAccepted,
                    onToggle = { termsAccepted = it },
                )
                else -> PermissionsStep(
                    storageGranted = storageGranted,
                    notifGranted = notifGranted,
                    onRequestStorage = requestStorage,
                    onRequestNotifications = requestNotifications,
                )
            }
        }

        // Bottom navigation bar
        Surface(
            color = palette.surface,
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                if (step == STEP_PERMISSIONS && !storageGranted) {
                    Text(
                        text = "Grant Storage Access to unlock Skip and finish setup.",
                        color = palette.warning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (step > STEP_INTRO) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            border = BorderStroke(1.dp, palette.border),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                tint = palette.text,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Back", color = palette.text, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    when (step) {
                        STEP_INTRO -> {
                            Button(
                                onClick = { step = STEP_THEME },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            ) {
                                Text("Get Started", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        STEP_THEME -> {
                            Button(
                                onClick = { step = STEP_TERMS },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            ) {
                                Text("Next", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        STEP_TERMS -> {
                            Button(
                                onClick = {
                                    scope.launch { OnboardingStore.setTermsAccepted(context, true) }
                                    step = STEP_PERMISSIONS
                                },
                                enabled = termsAccepted,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent,
                                    disabledContainerColor = palette.surfaceRaised,
                                    disabledContentColor = palette.muted,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            ) {
                                Text("Next", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        STEP_PERMISSIONS -> {
                            // Exact user rule:
                            // - Storage NOT granted -> Skip disabled, no Continue.
                            // - Storage GRANTED, Notifications NOT enabled -> Skip enabled, no Continue.
                            // - Storage GRANTED AND Notifications ENABLED -> Skip disappears, Continue pops in.
                            val bothReady = storageGranted && notifGranted
                            if (!bothReady) {
                                OutlinedButton(
                                    onClick = finishSetup,
                                    enabled = storageGranted,
                                    border = BorderStroke(
                                        1.dp,
                                        if (storageGranted) palette.accent else palette.border,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        text = "Skip",
                                        color = if (storageGranted) palette.accent else palette.muted,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = bothReady,
                                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                                exit = fadeOut(),
                            ) {
                                Button(
                                    onClick = finishSetup,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = palette.onAccent,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                                ) {
                                    Text("Continue", fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IntroStep() {
    val palette = LocalCrimsonPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.size(96.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(14.dp)) {
                Image(
                    painter = painterResource(R.drawable.ic_splash_logo),
                    contentDescription = "CrimsonFS logo",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = "Welcome to CrimsonFS",
            color = palette.text,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Fast, open-source file manager and multi-GB streaming archiver built for Android.",
            color = palette.muted,
            fontSize = 14.5.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(26.dp))
        IntroFeatureCard(
            icon = Icons.Outlined.Speed,
            title = "64-bit Streaming Engine",
            desc = "Blood + libarchive streams multi-GB ZIP64, TAR, 7z, and ISO archives in flat 256 KiB chunks.",
        )
        Spacer(Modifier.height(10.dp))
        IntroFeatureCard(
            icon = Icons.Outlined.Security,
            title = "Strict & Safe Handling",
            desc = "Zip-slip & symlink escape blocking, atomic writes, and strict .zip vs .mc* rules.",
        )
        Spacer(Modifier.height(10.dp))
        IntroFeatureCard(
            icon = Icons.Outlined.VerifiedUser,
            title = "Private & 100% FOSS",
            desc = "Zero ads, zero trackers, zero cloud uploads. Everything stays locally on your device.",
        )
    }
}

@Composable
private fun IntroFeatureCard(icon: ImageVector, title: String, desc: String) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                Spacer(Modifier.height(2.dp))
                Text(desc, color = palette.muted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun ThemeStep(themePrefs: ThemePrefs) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pairs = remember { ThemeRegistry.all.chunked(2) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text("Choose your theme", color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Changes apply instantly. You can switch anytime from the Themes tab.",
                color = palette.muted,
                fontSize = 13.5.sp,
            )
            Spacer(Modifier.height(8.dp))
        }

        item {
            val active = themePrefs.themeId == ThemeRegistry.SYSTEM_FOLLOW
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) palette.accent else palette.border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { scope.launch { ThemeStore.setTheme(context, ThemeRegistry.SYSTEM_FOLLOW) } },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Follow system", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Switches automatically between Crimson Light and Dark", color = palette.muted, fontSize = 12.sp)
                    }
                    if (active) {
                        Box(
                            modifier = Modifier.size(24.dp).clip(CircleShape).background(palette.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }

        items(pairs.size) { rowIdx ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pairs[rowIdx].forEach { item ->
                    OnboardingThemeTile(
                        item = item,
                        active = themePrefs.themeId == item.id,
                        modifier = Modifier.weight(1f),
                        onClick = { scope.launch { ThemeStore.setTheme(context, item.id) } },
                    )
                }
                if (pairs[rowIdx].size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun OnboardingThemeTile(
    item: CrimsonThemePalette,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) palette.accent else palette.border),
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp))) {
                Box(Modifier.weight(1f).fillMaxSize().background(item.bg))
                Box(Modifier.weight(1f).fillMaxSize().background(item.surface))
                Box(Modifier.weight(1f).fillMaxSize().background(item.accent))
                Box(Modifier.weight(1f).fillMaxSize().background(item.accentAlt))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.displayName, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.subtitle, color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (active) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun TermsStep(
    accepted: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text("Terms & Conditions", color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Please review and accept before granting device permissions.",
            color = palette.muted,
            fontSize = 13.5.sp,
        )
        Spacer(Modifier.height(14.dp))

        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TermsSection(
                    title = "1. Open-Source License (MIT)",
                    body = "CrimsonFS is free, open-source software provided \"as is\", without warranty of any kind. Source code and license terms are published on GitHub.",
                )
                TermsSection(
                    title = "2. Local-Only Privacy",
                    body = "CrimsonFS contains no ads, analytics, tracking SDKs, or cloud uploads. All browsing, archiving, and file transfers execute locally on your device.",
                )
                TermsSection(
                    title = "3. Your Responsibility for Files",
                    body = "Moving, overwriting, extracting, or deleting files permanently changes device storage. Always keep backups of important data before bulk operations.",
                )
                TermsSection(
                    title = "4. Android Storage & Filesystem Limits",
                    body = "Access to /Android/data and /Android/obb depends on Android OS rules (SAF or optional Shizuku). FAT32 SD cards physically cap single files at 4 GiB − 1 byte; internal storage and exFAT support larger files.",
                )
                TermsSection(
                    title = "5. Archive & Minecraft Classification",
                    body = "Files ending in .zip (including .mcpack.zip) always open as regular ZIP archives. Explicit .mcpack, .mcaddon, .mcworld, and .mctemplate files launch Minecraft Bedrock on tap.",
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Surface(
            color = if (accepted) palette.accentSoft else palette.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (accepted) palette.accent else palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onToggle(!accepted) },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = accepted,
                    onCheckedChange = { onToggle(it) },
                    colors = CheckboxDefaults.colors(
                        checkedColor = palette.accent,
                        checkmarkColor = palette.onAccent,
                    ),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "I have read and agree to the Terms & Conditions",
                    color = palette.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun TermsSection(title: String, body: String) {
    val palette = LocalCrimsonPalette.current
    Column {
        Text(title, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
        Spacer(Modifier.height(2.dp))
        Text(body, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun PermissionsStep(
    storageGranted: Boolean,
    notifGranted: Boolean,
    onRequestStorage: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text("Permissions", color = palette.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Storage access is required to browse and extract files. Notifications are optional for live transfer progress.",
            color = palette.muted,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
        )
        Spacer(Modifier.height(20.dp))

        PermissionCard(
            icon = Icons.Outlined.FolderOpen,
            title = "Storage Access",
            badgeText = if (storageGranted) "Granted" else "Required",
            badgeIsPositive = storageGranted,
            badgeIsImportant = !storageGranted,
            description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                "All Files Access lets CrimsonFS read, create, extract, and organize files across shared storage."
            } else {
                "Read and write storage access lets CrimsonFS browse and extract files."
            },
            actionLabel = if (storageGranted) "Granted" else "Grant Access",
            actionEnabled = !storageGranted,
            onAction = onRequestStorage,
        )

        Spacer(Modifier.height(14.dp))

        PermissionCard(
            icon = Icons.Outlined.Notifications,
            title = "Notifications",
            badgeText = if (notifGranted) "Enabled" else "Optional",
            badgeIsPositive = notifGranted,
            badgeIsImportant = false,
            description = "Shows live MB/s progress, current filename, and a Cancel button during multi-GB archive transfers.",
            actionLabel = if (notifGranted) "Enabled" else "Enable",
            actionEnabled = !notifGranted,
            onAction = onRequestNotifications,
        )

        Spacer(Modifier.height(18.dp))

        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = when {
                    !storageGranted -> "Step 1: Grant Storage Access above. Skip stays locked until storage is enabled."
                    !notifGranted -> "Storage is ready! You can tap Skip now, or enable Notifications to show Continue."
                    else -> "All set! Both permissions are ready — tap Continue to open CrimsonFS."
                },
                color = palette.muted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    badgeText: String,
    badgeIsPositive: Boolean,
    badgeIsImportant: Boolean,
    description: String,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
) {
    val palette = LocalCrimsonPalette.current
    val badgeBg = when {
        badgeIsPositive -> palette.success.copy(alpha = 0.16f)
        badgeIsImportant -> palette.accentSoft
        else -> palette.surfaceRaised
    }
    val badgeFg = when {
        badgeIsPositive -> palette.success
        badgeIsImportant -> palette.accent
        else -> palette.muted
    }
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            if (badgeIsPositive) 1.25.dp else 1.dp,
            if (badgeIsPositive) palette.success else palette.border,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (badgeIsPositive) palette.success.copy(alpha = 0.16f) else palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (badgeIsPositive) Icons.Outlined.Check else icon,
                        contentDescription = null,
                        tint = if (badgeIsPositive) palette.success else palette.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(badgeText, color = badgeFg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(description, color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            if (actionEnabled) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (badgeIsImportant) palette.accent else palette.surfaceRaised,
                        contentColor = if (badgeIsImportant) palette.onAccent else palette.text,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun hasStoragePermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        read && write
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        enabled
    }
}
