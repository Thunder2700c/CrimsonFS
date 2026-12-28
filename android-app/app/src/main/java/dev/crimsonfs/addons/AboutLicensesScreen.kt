package dev.crimsonfs.addons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crimsonfs.ui.theme.LocalCrimsonPalette

private data class LicenseEntry(val name: String, val license: String, val url: String, val note: String)

private val LICENSES = listOf(
    LicenseEntry("CrimsonFS", "MIT License", "https://github.com/Thunder2700c/CrimsonFS", "Core Android app & Blood archive orchestrator."),
    LicenseEntry("libarchive 3.8.12", "BSD-2-Clause", "https://github.com/libarchive/libarchive", "Streaming multi-format archive reader/writer (CVE-2026-14164 patched)."),
    LicenseEntry("zstd 1.5.7", "BSD-3-Clause", "https://github.com/facebook/zstd", "Static Zstandard codec linked into libarchive."),
    LicenseEntry("lz4 1.10.0", "BSD-2-Clause", "https://github.com/lz4/lz4", "Static LZ4 codec linked into libarchive."),
    LicenseEntry("Blood 0.0.25", "Open Source", "https://github.com/anomalyco/blood", "Systems compiler/runtime powering crimson-core."),
    LicenseEntry("zip4j 2.12.0", "Apache-2.0", "https://github.com/srikanth-lingala/zip4j", "AES-256 encrypted ZIP, split ZIP & atomic in-place edits."),
    LicenseEntry("androidx.biometric 1.4.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/biometric", "Biometric / device credential authentication inside CrimsonFS."),
    LicenseEntry("Jetpack Compose & AndroidX", "Apache-2.0", "https://source.android.com", "UI toolkit, DataStore, DocumentFile, SplashScreen, ProfileInstaller."),
    LicenseEntry("Shizuku API / Provider 13.1.5", "Apache-2.0", "https://github.com/RikkaApps/Shizuku-API", "Optional privileged storage backend."),
    LicenseEntry("jaudiotagger 2.3.13", "LGPL-2.1+", "https://github.com/Adonai/jaudiotagger", "Audio metadata & cover art editor. Full CrimsonFS source is published openly for LGPL compliance."),
)

@Composable
fun AboutLicensesScreen(onBack: () -> Unit) {
    val palette = LocalCrimsonPalette.current
    BackHandler { onBack() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.text)
            }
            Text("About & Open-Source Licenses", color = palette.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(LICENSES, key = { it.name }) { entry ->
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(entry.name, color = palette.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(entry.license, color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                        }
                        Text(entry.note, color = palette.muted, fontSize = 12.sp)
                        Text(entry.url, color = palette.muted, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
