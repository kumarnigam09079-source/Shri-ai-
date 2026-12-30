package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.shriDataStore by preferencesDataStore(name = "shri_ai_settings")

enum class AppLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String,
    val speechLocaleTag: String
) {
    ENGLISH("en", "English", "English", "en-IN"),
    HINDI("hi", "Hindi", "हिन्दी", "hi-IN"),
    HINGLISH("hinglish", "Hinglish", "Hinglish", "en-IN");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

data class UserPreferences(
    val isDarkTheme: Boolean = true,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val voiceEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val voiceVolume: Float = 1.0f,
    val isMuted: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val continuousConversation: Boolean = false,
    val selectedVoiceName: String? = null,
    val offlineModeOnly: Boolean = false,
    val lockScreenAssistEnabled: Boolean = true,
    val skipCallConfirmation: Boolean = false,
    val rememberedPermissionsGranted: Set<String> = emptySet(),
    val askedPermissionsOnce: Set<String> = emptySet()
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LANGUAGE = stringPreferencesKey("language")
        val VOICE_ENABLED = booleanPreferencesKey("voice_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val VOICE_VOLUME = floatPreferencesKey("voice_volume")
        val IS_MUTED = booleanPreferencesKey("is_muted")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val CONTINUOUS_CONVERSATION = booleanPreferencesKey("continuous_conversation")
        val SELECTED_VOICE_NAME = stringPreferencesKey("selected_voice_name")
        val OFFLINE_MODE_ONLY = booleanPreferencesKey("offline_mode_only")
        val LOCK_SCREEN_ASSIST = booleanPreferencesKey("lock_screen_assist")
        val SKIP_CALL_CONFIRMATION = booleanPreferencesKey("skip_call_confirmation")
        val GRANTED_PERMISSIONS = stringSetPreferencesKey("granted_permissions")
        val ASKED_PERMISSIONS = stringSetPreferencesKey("asked_permissions")
    }

    val preferences: Flow<UserPreferences> = context.shriDataStore.data.map { prefs ->
        UserPreferences(
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            voiceEnabled = prefs[Keys.VOICE_ENABLED] ?: true,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
            voiceVolume = (prefs[Keys.VOICE_VOLUME] ?: 1.0f).coerceIn(0.2f, 1.0f),
            isMuted = prefs[Keys.IS_MUTED] ?: false,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            continuousConversation = prefs[Keys.CONTINUOUS_CONVERSATION] ?: false,
            selectedVoiceName = prefs[Keys.SELECTED_VOICE_NAME]?.takeIf { it.isNotBlank() },
            offlineModeOnly = prefs[Keys.OFFLINE_MODE_ONLY] ?: false,
            lockScreenAssistEnabled = prefs[Keys.LOCK_SCREEN_ASSIST] ?: true,
            skipCallConfirmation = prefs[Keys.SKIP_CALL_CONFIRMATION] ?: false,
            rememberedPermissionsGranted = prefs[Keys.GRANTED_PERMISSIONS] ?: emptySet(),
            askedPermissionsOnce = prefs[Keys.ASKED_PERMISSIONS] ?: emptySet()
        )
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.shriDataStore.edit { it[Keys.DARK_THEME] = isDark }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.shriDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setVoiceEnabled(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.VOICE_ENABLED] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.shriDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setVoiceVolume(volume: Float) {
        context.shriDataStore.edit { it[Keys.VOICE_VOLUME] = volume.coerceIn(0.2f, 1.0f) }
    }

    suspend fun setMuted(muted: Boolean) {
        context.shriDataStore.edit { it[Keys.IS_MUTED] = muted }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setContinuousConversation(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.CONTINUOUS_CONVERSATION] = enabled }
    }

    suspend fun setSelectedVoiceName(voiceName: String?) {
        context.shriDataStore.edit { prefs ->
            if (voiceName.isNullOrBlank()) {
                prefs.remove(Keys.SELECTED_VOICE_NAME)
            } else {
                prefs[Keys.SELECTED_VOICE_NAME] = voiceName
            }
        }
    }

    suspend fun setOfflineModeOnly(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.OFFLINE_MODE_ONLY] = enabled }
    }

    suspend fun setLockScreenAssistEnabled(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.LOCK_SCREEN_ASSIST] = enabled }
    }

    suspend fun setSkipCallConfirmation(enabled: Boolean) {
        context.shriDataStore.edit { it[Keys.SKIP_CALL_CONFIRMATION] = enabled }
    }

    suspend fun recordPermissionResult(permission: String, granted: Boolean) {
        context.shriDataStore.edit { prefs ->
            val asked = (prefs[Keys.ASKED_PERMISSIONS] ?: emptySet()) + permission
            prefs[Keys.ASKED_PERMISSIONS] = asked
            val remembered = prefs[Keys.GRANTED_PERMISSIONS] ?: emptySet()
            prefs[Keys.GRANTED_PERMISSIONS] = if (granted) remembered + permission else remembered - permission
        }
    }

    suspend fun syncGrantedPermissions(grantedNow: Set<String>) {
        context.shriDataStore.edit { prefs ->
            prefs[Keys.GRANTED_PERMISSIONS] = grantedNow
        }
    }
}
