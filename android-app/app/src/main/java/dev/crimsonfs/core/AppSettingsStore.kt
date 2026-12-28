package dev.crimsonfs.core

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.crimsonfs.addons.zip4j.SplitPartPreset
import dev.crimsonfs.ui.theme.themeDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class DefaultConflictPolicy(val label: String) {
    ASK("Ask"),
    OVERWRITE("Overwrite"),
    SKIP("Skip"),
    RENAME("Auto-rename"),
    ;

    fun toTransferPolicyOrNull(): ConflictPolicy? = when (this) {
        ASK -> null
        OVERWRITE -> ConflictPolicy.OVERWRITE
        SKIP -> ConflictPolicy.SKIP
        RENAME -> ConflictPolicy.RENAME
    }

    fun toExtractPolicy(): ConflictPolicy = when (this) {
        ASK, OVERWRITE -> ConflictPolicy.OVERWRITE
        SKIP -> ConflictPolicy.SKIP
        RENAME -> ConflictPolicy.RENAME
    }
}

@Immutable
data class AppSettings(
    val showStorageCardInSubfolders: Boolean = false,
    val defaultConflictPolicy: DefaultConflictPolicy = DefaultConflictPolicy.ASK,
    val confirmPermanentDelete: Boolean = true,
    val defaultArchiveFormat: OutputFormat = OutputFormat.ZIP,
    val defaultSplitPreset: SplitPartPreset = SplitPartPreset.NONE,
    val listCompact: Boolean = true,
)

object AppSettingsStore {
    private val KEY_STORAGE_CARD_SUB = booleanPreferencesKey("settings_storage_card_subfolders")
    private val KEY_CONFLICT = stringPreferencesKey("settings_default_conflict")
    private val KEY_CONFIRM_DELETE = booleanPreferencesKey("settings_confirm_perm_delete")
    private val KEY_ARCHIVE_FMT = stringPreferencesKey("settings_default_archive_fmt")
    private val KEY_SPLIT_PRESET = stringPreferencesKey("settings_default_split_preset")
    private val KEY_LIST_COMPACT = booleanPreferencesKey("settings_list_compact")

    fun flow(context: Context): Flow<AppSettings> = context.themeDataStore.data.map { p ->
        AppSettings(
            showStorageCardInSubfolders = p[KEY_STORAGE_CARD_SUB] ?: false,
            defaultConflictPolicy = DefaultConflictPolicy.entries.firstOrNull { it.name == p[KEY_CONFLICT] }
                ?: DefaultConflictPolicy.ASK,
            confirmPermanentDelete = p[KEY_CONFIRM_DELETE] ?: true,
            defaultArchiveFormat = OutputFormat.entries.firstOrNull { it.name == p[KEY_ARCHIVE_FMT] }
                ?: OutputFormat.ZIP,
            defaultSplitPreset = SplitPartPreset.entries.firstOrNull { it.name == p[KEY_SPLIT_PRESET] }
                ?: SplitPartPreset.NONE,
            listCompact = p[KEY_LIST_COMPACT] ?: true,
        )
    }

    suspend fun setShowStorageCardInSubfolders(context: Context, show: Boolean) {
        context.themeDataStore.edit { it[KEY_STORAGE_CARD_SUB] = show }
    }

    suspend fun setDefaultConflictPolicy(context: Context, policy: DefaultConflictPolicy) {
        context.themeDataStore.edit { it[KEY_CONFLICT] = policy.name }
    }

    suspend fun setConfirmPermanentDelete(context: Context, confirm: Boolean) {
        context.themeDataStore.edit { it[KEY_CONFIRM_DELETE] = confirm }
    }

    suspend fun setDefaultArchiveFormat(context: Context, fmt: OutputFormat) {
        context.themeDataStore.edit { it[KEY_ARCHIVE_FMT] = fmt.name }
    }

    suspend fun setDefaultSplitPreset(context: Context, preset: SplitPartPreset) {
        context.themeDataStore.edit { it[KEY_SPLIT_PRESET] = preset.name }
    }

    suspend fun setListCompact(context: Context, compact: Boolean) {
        context.themeDataStore.edit { it[KEY_LIST_COMPACT] = compact }
    }
}
