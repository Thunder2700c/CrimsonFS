package dev.crimsonfs.addons.security

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.crimsonfs.ui.theme.themeDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SecurityLockPrefs(
    val appLockEnabled: Boolean = false,
    val lockedFolders: Set<String> = emptySet(),
)

object SecurityLockStore {
    private val KEY_APP_LOCK = booleanPreferencesKey("security_app_lock")
    private val KEY_LOCKED_FOLDERS = stringSetPreferencesKey("security_locked_folders")

    fun flow(context: Context): Flow<SecurityLockPrefs> = context.themeDataStore.data.map { p ->
        SecurityLockPrefs(
            appLockEnabled = p[KEY_APP_LOCK] ?: false,
            lockedFolders = p[KEY_LOCKED_FOLDERS] ?: emptySet(),
        )
    }

    suspend fun setAppLock(context: Context, enabled: Boolean) {
        context.themeDataStore.edit { it[KEY_APP_LOCK] = enabled }
    }

    suspend fun toggleLockedFolder(context: Context, path: String) {
        context.themeDataStore.edit { p ->
            val cur = p[KEY_LOCKED_FOLDERS] ?: emptySet()
            p[KEY_LOCKED_FOLDERS] = if (path in cur) cur - path else cur + path
        }
    }
}
