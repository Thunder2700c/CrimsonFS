package dev.crimsonfs

import android.app.Application
import dev.crimsonfs.core.CrimsonNative

class CrimsonApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Touch CrimsonNative early so missing ABI issues surface clearly in logs.
        CrimsonNative.isLoaded
    }
}
