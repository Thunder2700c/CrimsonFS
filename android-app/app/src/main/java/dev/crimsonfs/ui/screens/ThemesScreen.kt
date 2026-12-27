package dev.crimsonfs.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.R
import dev.crimsonfs.ui.theme.CrimsonThemePalette
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import dev.crimsonfs.ui.theme.ThemePrefs
import dev.crimsonfs.ui.theme.ThemeRegistry
import dev.crimsonfs.ui.theme.ThemeStore
import kotlinx.coroutines.launch

@Composable
fun ThemesScreen(themePrefs: ThemePrefs) {
    val palette = LocalCrimsonPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().background(palette.bg),
    ) {
        item {
            Text("Themes", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }

        // System Follow option
        item {
            val active = themePrefs.themeId == ThemeRegistry.SYSTEM_FOLLOW
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) palette.accent else palette.border),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                    scope.launch { ThemeStore.setTheme(context, ThemeRegistry.SYSTEM_FOLLOW) }
                },
            ) {
                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Follow system", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Switches automatically between Crimson Light and Dark", color = palette.muted, fontSize = 12.sp)
                    }
                    if (active) Text("Active", color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // 2-column bounded Bento grid of all 10 built-in themes
        val pairs = ThemeRegistry.all.chunked(2)
        items(pairs.size) { rowIdx ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pairs[rowIdx].forEach { t ->
                    ThemeCard(
                        item = t,
                        active = themePrefs.themeId == t.id,
                        modifier = Modifier.weight(1f),
                        onClick = { scope.launch { ThemeStore.setTheme(context, t.id) } },
                    )
                }
                if (pairs[rowIdx].size == 1) Spacer(Modifier.weight(1f))
            }
        }

        // Background overlay controls
        item {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Background overlay", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    Text("Keep filenames crisp over custom pictures", color = palette.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Dim", color = palette.text, fontSize = 13.sp)
                        Text("${(themePrefs.scrimOpacity * 100).toInt()}%", color = palette.muted, fontSize = 12.5.sp)
                    }
                    Slider(
                        value = themePrefs.scrimOpacity,
                        onValueChange = { v -> scope.launch { ThemeStore.setOverlay(context, v, themePrefs.blurRadiusDp) } },
                        valueRange = 0.60f..0.95f,
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Blur", color = palette.text, fontSize = 13.sp)
                        Text("${themePrefs.blurRadiusDp.toInt()} dp", color = palette.muted, fontSize = 12.5.sp)
                    }
                    Slider(
                        value = themePrefs.blurRadiusDp,
                        onValueChange = { v -> scope.launch { ThemeStore.setOverlay(context, themePrefs.scrimOpacity, v) } },
                        valueRange = 0f..16f,
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                    )
                }
            }
        }

        // App icon preview
        item {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_splash_logo),
                        contentDescription = "CrimsonFS logo",
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(palette.bg).padding(4.dp),
                    )
                    Column {
                        Text("CrimsonFS Icon", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Adaptive, Round, Monochrome & Splash ready", color = palette.muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeCard(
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
            Text(item.displayName, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            Text(item.subtitle, color = palette.muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}
