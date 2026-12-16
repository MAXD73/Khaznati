package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.SecuritySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.securityDataStore by preferencesDataStore(name = "khaznaty_security_prefs")

class LocalSecurityPreferences(private val context: Context) {
    private object Keys {
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val REQUIRE_AUTH_ON_TRANSFER = booleanPreferencesKey("require_auth_on_transfer")
        val THEME = stringPreferencesKey("theme_mode")
        val GUEST_MODE = booleanPreferencesKey("guest_mode_enabled")
        val TUTORIAL_COMPLETED = booleanPreferencesKey("tutorial_completed")
    }

    val securityFlow: Flow<SecuritySettings> = context.securityDataStore.data.map { prefs ->
        SecuritySettings(
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH],
            pinSalt = prefs[Keys.PIN_SALT],
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            requireAuthOnTransfer = prefs[Keys.REQUIRE_AUTH_ON_TRANSFER] ?: true,
        )
    }

    val themeFlow: Flow<String> = context.securityDataStore.data.map { prefs ->
        prefs[Keys.THEME] ?: "dark"
    }

    val guestModeFlow: Flow<Boolean> = context.securityDataStore.data.map { prefs ->
        prefs[Keys.GUEST_MODE] ?: false
    }

    val tutorialCompletedFlow: Flow<Boolean> = context.securityDataStore.data.map { prefs ->
        prefs[Keys.TUTORIAL_COMPLETED] ?: false
    }

    suspend fun saveSecurity(settings: SecuritySettings) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.PIN_ENABLED] = settings.pinEnabled
            if (settings.pinHash != null) prefs[Keys.PIN_HASH] = settings.pinHash else prefs.remove(Keys.PIN_HASH)
            if (settings.pinSalt != null) prefs[Keys.PIN_SALT] = settings.pinSalt else prefs.remove(Keys.PIN_SALT)
            prefs[Keys.BIOMETRIC_ENABLED] = settings.biometricEnabled
            prefs[Keys.REQUIRE_AUTH_ON_TRANSFER] = settings.requireAuthOnTransfer
        }
    }

    suspend fun saveTheme(theme: String) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.THEME] = theme
        }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.GUEST_MODE] = enabled
        }
    }

    suspend fun setTutorialCompleted(completed: Boolean) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.TUTORIAL_COMPLETED] = completed
        }
    }
}
