package dev.crimsonfs.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.crimsonfs.ui.theme.themeDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class SortMode(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date"),
    TYPE("Type"),
}

enum class ViewMode(val label: String) {
    COMPACT("Compact"),
    LIST("List"),
    BENTO("Bento"),
}

data class BrowserPrefs(
    val sortMode: SortMode = SortMode.NAME,
    val ascending: Boolean = true,
    val showHidden: Boolean = false,
    val viewMode: ViewMode = ViewMode.COMPACT,
)

object BrowserPrefsStore {
    private val KEY_SORT = stringPreferencesKey("browser_sort_mode")
    private val KEY_ASC = booleanPreferencesKey("browser_sort_asc")
    private val KEY_HIDDEN = booleanPreferencesKey("browser_show_hidden")
    private val KEY_VIEW = stringPreferencesKey("browser_view_mode")

    fun flow(context: Context): Flow<BrowserPrefs> = context.themeDataStore.data.map { p ->
        BrowserPrefs(
            sortMode = SortMode.entries.firstOrNull { it.name == p[KEY_SORT] } ?: SortMode.NAME,
            ascending = p[KEY_ASC] ?: true,
            showHidden = p[KEY_HIDDEN] ?: false,
            viewMode = ViewMode.entries.firstOrNull { it.name == p[KEY_VIEW] } ?: ViewMode.COMPACT,
        )
    }

    suspend fun setSort(context: Context, mode: SortMode, ascending: Boolean) {
        context.themeDataStore.edit {
            it[KEY_SORT] = mode.name
            it[KEY_ASC] = ascending
        }
    }

    suspend fun setShowHidden(context: Context, show: Boolean) {
        context.themeDataStore.edit { it[KEY_HIDDEN] = show }
    }

    suspend fun setViewMode(context: Context, mode: ViewMode) {
        context.themeDataStore.edit { it[KEY_VIEW] = mode.name }
    }
}
