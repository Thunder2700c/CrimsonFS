package dev.crimsonfs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dev.crimsonfs.ui.CrimsonApp
import dev.crimsonfs.ui.theme.CrimsonTheme
import dev.crimsonfs.ui.theme.ThemePrefs
import dev.crimsonfs.ui.theme.ThemeStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by ThemeStore.flow(this).collectAsState(initial = ThemePrefs())
            CrimsonTheme(themeId = prefs.themeId) {
                CrimsonApp(themePrefs = prefs)
            }
        }
    }
}
