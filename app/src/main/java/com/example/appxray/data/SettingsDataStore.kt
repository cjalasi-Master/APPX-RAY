package com.example.appxray.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appxrayDataStore by preferencesDataStore(name = "appxray_settings")

data class UserSettings(
    val themePreference: ThemePreference = ThemePreference.DARK,
    val redactSecrets: Boolean = true,
    val includeSystemApps: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    private val keyTheme = stringPreferencesKey("theme_pref")
    private val keyRedact = booleanPreferencesKey("redact_secrets")
    private val keySystemApps = booleanPreferencesKey("include_system_apps")

    val settings: Flow<UserSettings> = context.appxrayDataStore.data.map { prefs ->
        val themeName = prefs[keyTheme] ?: ThemePreference.DARK.name
        val theme = ThemePreference.entries.firstOrNull { it.name == themeName } ?: ThemePreference.DARK
        UserSettings(
            themePreference = theme,
            redactSecrets = prefs[keyRedact] ?: true,
            includeSystemApps = prefs[keySystemApps] ?: false
        )
    }

    suspend fun setTheme(pref: ThemePreference) {
        context.appxrayDataStore.edit { it[keyTheme] = pref.name }
    }

    suspend fun setRedactSecrets(enabled: Boolean) {
        context.appxrayDataStore.edit { it[keyRedact] = enabled }
    }

    suspend fun setIncludeSystemApps(enabled: Boolean) {
        context.appxrayDataStore.edit { it[keySystemApps] = enabled }
    }
}
