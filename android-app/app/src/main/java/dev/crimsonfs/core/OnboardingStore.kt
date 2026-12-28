package dev.crimsonfs.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.crimsonfs.ui.theme.themeDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class OnboardingState(
    val completed: Boolean = false,
    val termsAccepted: Boolean = false,
)

object OnboardingStore {
    private val KEY_COMPLETED = booleanPreferencesKey("onboarding_completed")
    private val KEY_TERMS_ACCEPTED = booleanPreferencesKey("terms_accepted")

    fun flow(context: Context): Flow<OnboardingState> = context.themeDataStore.data.map { p ->
        OnboardingState(
            completed = p[KEY_COMPLETED] ?: false,
            termsAccepted = p[KEY_TERMS_ACCEPTED] ?: false,
        )
    }

    suspend fun setTermsAccepted(context: Context, accepted: Boolean) {
        context.themeDataStore.edit {
            it[KEY_TERMS_ACCEPTED] = accepted
        }
    }

    suspend fun complete(context: Context, termsAccepted: Boolean) {
        context.themeDataStore.edit {
            it[KEY_TERMS_ACCEPTED] = termsAccepted
            it[KEY_COMPLETED] = true
        }
    }

    suspend fun reset(context: Context) {
        context.themeDataStore.edit {
            it[KEY_COMPLETED] = false
        }
    }
}
