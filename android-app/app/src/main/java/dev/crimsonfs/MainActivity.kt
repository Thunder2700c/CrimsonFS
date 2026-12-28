package dev.crimsonfs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dev.crimsonfs.core.OnboardingStore
import dev.crimsonfs.ui.CrimsonApp
import dev.crimsonfs.ui.screens.OnboardingScreen
import dev.crimsonfs.ui.theme.CrimsonTheme
import dev.crimsonfs.ui.theme.LocalCrimsonPalette
import dev.crimsonfs.ui.theme.ThemePrefs
import dev.crimsonfs.ui.theme.ThemeStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by ThemeStore.flow(this).collectAsState(initial = ThemePrefs())
            val onboardingState by OnboardingStore.flow(this).collectAsState(initial = null)
            CrimsonTheme(themeId = prefs.themeId) {
                when (val state = onboardingState) {
                    null -> Box(Modifier.fillMaxSize().background(LocalCrimsonPalette.current.bg))
                    else -> if (!state.completed) {
                        OnboardingScreen(
                            themePrefs = prefs,
                            onComplete = {},
                        )
                    } else {
                        CrimsonApp(themePrefs = prefs)
                    }
                }
            }
        }
    }
}
