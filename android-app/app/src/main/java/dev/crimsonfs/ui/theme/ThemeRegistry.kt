package dev.crimsonfs.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.themeDataStore by preferencesDataStore(name = "crimsonfs_theme")

@Immutable
data class CrimsonThemePalette(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentAlt: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
)

object ThemeRegistry {
    const val SYSTEM_FOLLOW = "system_follow"

    val all: List<CrimsonThemePalette> = listOf(
        CrimsonThemePalette(
            "crimson_dark", "Crimson Dark", "Default", true,
            Color(0xFF0B0B0F), Color(0xFF14141B), Color(0xFF1D1D26), Color(0xFF252532),
            Color(0xFFF5F5F7), Color(0xFF9898A8), Color(0xFFE11D48), Color(0xFFDC2626),
            Color(0xFF2B131A), Color.White, Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFFEF4444),
        ),
        CrimsonThemePalette(
            "crimson_light", "Crimson Light", "Clean light", false,
            Color(0xFFF7F6F4), Color(0xFFFFFFFF), Color(0xFFEFECE8), Color(0xFFE2DDD7),
            Color(0xFF121216), Color(0xFF5F5D66), Color(0xFFBE123C), Color(0xFF9F1239),
            Color(0xFFFDECEF), Color.White, Color(0xFF15803D), Color(0xFFB45309), Color(0xFFB91C1C),
        ),
        CrimsonThemePalette(
            "crimson_amoled", "Crimson AMOLED", "Pure black", true,
            Color(0xFF000000), Color(0xFF0E0E13), Color(0xFF17171E), Color(0xFF23232E),
            Color(0xFFF8F8FA), Color(0xFF9494A3), Color(0xFFEF4444), Color(0xFFDC2626),
            Color(0xFF2A1012), Color.White, Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFFF87171),
        ),
        CrimsonThemePalette(
            "hutao_dark", "Hu Tao Dark", "Walnut & amber", true,
            Color(0xFF120D0E), Color(0xFF1D1416), Color(0xFF281C1F), Color(0xFF3A282B),
            Color(0xFFFAF2EE), Color(0xFFB89D99), Color(0xFFE03A2E), Color(0xFFF59E0B),
            Color(0xFF331716), Color.White, Color(0xFF4ADE80), Color(0xFFFBBF24), Color(0xFFF87171),
        ),
        CrimsonThemePalette(
            "hutao_light", "Hu Tao Light", "Warm paper", false,
            Color(0xFFFAF5F0), Color(0xFFFFFFFF), Color(0xFFF2EAE2), Color(0xFFE3D6CB),
            Color(0xFF2B1B18), Color(0xFF785D57), Color(0xFFC82820), Color(0xFFD97706),
            Color(0xFFFCEAE7), Color.White, Color(0xFF15803D), Color(0xFFB45309), Color(0xFFB91C1C),
        ),
        CrimsonThemePalette(
            "skirk_dark", "Skirk Abyssal", "Violet & ice", true,
            Color(0xFF080912), Color(0xFF111324), Color(0xFF181B33), Color(0xFF262B4A),
            Color(0xFFEEF2FF), Color(0xFF949EC4), Color(0xFF8B5CF6), Color(0xFF38BDF8),
            Color(0xFF1E1938), Color.White, Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFFB7185),
        ),
        CrimsonThemePalette(
            "artoria_light", "Artoria Royal", "Royal blue", false,
            Color(0xFFF5F7FB), Color(0xFFFFFFFF), Color(0xFFEBF0F7), Color(0xFFD4DCE8),
            Color(0xFF111827), Color(0xFF556072), Color(0xFF1D4ED8), Color(0xFFCA8A04),
            Color(0xFFE8EFFD), Color.White, Color(0xFF15803D), Color(0xFFA16207), Color(0xFFB91C1C),
        ),
        CrimsonThemePalette(
            "artoria_alter_dark", "Artoria Alter", "Obsidian gold", true,
            Color(0xFF0C0C10), Color(0xFF181820), Color(0xFF21212C), Color(0xFF31313F),
            Color(0xFFF3F4F6), Color(0xFF9C9CAF), Color(0xFFBE185D), Color(0xFFEAB308),
            Color(0xFF2C1420), Color.White, Color(0xFF4ADE80), Color(0xFFEAB308), Color(0xFFF43F5E),
        ),
        CrimsonThemePalette(
            "star_platinum_dark", "Star Platinum", "Indigo & gold", true,
            Color(0xFF0A0B14), Color(0xFF151626), Color(0xFF1E2036), Color(0xFF2D2F4D),
            Color(0xFFF3F1FA), Color(0xFF9E9BBA), Color(0xFF7C3AED), Color(0xFFFACC15),
            Color(0xFF22183B), Color.White, Color(0xFF4ADE80), Color(0xFFFACC15), Color(0xFFF87171),
        ),
        CrimsonThemePalette(
            "golden_wind_light", "Golden Wind", "Marble & gold", false,
            Color(0xFFFAF8F2), Color(0xFFFFFFFF), Color(0xFFF2EDE1), Color(0xFFE1D9C8),
            Color(0xFF231E17), Color(0xFF6F6556), Color(0xFFB45309), Color(0xFFE11D48),
            Color(0xFFFBF0DC), Color.White, Color(0xFF15803D), Color(0xFFB45309), Color(0xFFBE123C),
        ),
    )

    fun byId(id: String, systemDark: Boolean): CrimsonThemePalette =
        if (id == SYSTEM_FOLLOW) {
            all.first { it.id == if (systemDark) "crimson_dark" else "crimson_light" }
        } else {
            all.firstOrNull { it.id == id } ?: all.first()
        }
}

data class ThemePrefs(
    val themeId: String = "crimson_dark",
    val scrimOpacity: Float = 0.82f,
    val blurRadiusDp: Float = 6f,
    val customBgUri: String? = null,
)

object ThemeStore {
    private val KEY_THEME = stringPreferencesKey("theme_id")
    private val KEY_SCRIM = floatPreferencesKey("scrim_opacity")
    private val KEY_BLUR = floatPreferencesKey("blur_radius_dp")
    private val KEY_BG_URI = stringPreferencesKey("custom_bg_uri")

    fun flow(context: Context): Flow<ThemePrefs> = context.themeDataStore.data.map { p ->
        ThemePrefs(
            themeId = p[KEY_THEME] ?: "crimson_dark",
            scrimOpacity = (p[KEY_SCRIM] ?: 0.82f).coerceIn(0.60f, 0.95f),
            blurRadiusDp = (p[KEY_BLUR] ?: 6f).coerceIn(0f, 16f),
            customBgUri = p[KEY_BG_URI],
        )
    }

    suspend fun setTheme(context: Context, id: String) {
        context.themeDataStore.edit { it[KEY_THEME] = id }
    }

    suspend fun setOverlay(context: Context, scrim: Float, blur: Float) {
        context.themeDataStore.edit {
            it[KEY_SCRIM] = scrim.coerceIn(0.60f, 0.95f)
            it[KEY_BLUR] = blur.coerceIn(0f, 16f)
        }
    }

    suspend fun setCustomBgUri(context: Context, uri: String?) {
        context.themeDataStore.edit {
            if (uri == null) it.remove(KEY_BG_URI) else it[KEY_BG_URI] = uri
        }
    }
}

val LocalCrimsonPalette = staticCompositionLocalOf { ThemeRegistry.all.first() }

private fun CrimsonThemePalette.toColorScheme(): ColorScheme =
    if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            secondary = accentAlt,
            background = bg,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceRaised,
            onSurfaceVariant = muted,
            outline = border,
            error = danger,
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            secondary = accentAlt,
            background = bg,
            onBackground = text,
            surface = surface,
            onSurface = text,
            surfaceVariant = surfaceRaised,
            onSurfaceVariant = muted,
            outline = border,
            error = danger,
        )
    }

@Composable
fun CrimsonTheme(
    themeId: String,
    content: @Composable () -> Unit,
) {
    val palette = ThemeRegistry.byId(themeId, isSystemInDarkTheme())
    CompositionLocalProvider(LocalCrimsonPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            content = content,
        )
    }
}
