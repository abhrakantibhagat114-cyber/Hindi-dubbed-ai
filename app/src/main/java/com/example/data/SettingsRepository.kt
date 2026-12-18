package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppPreferences
import com.example.model.ProcessingMode
import com.example.model.VoiceGender
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hindidub_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PROCESSING_MODE = stringPreferencesKey("processing_mode")
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val PRESERVE_BG_PERCENT = intPreferencesKey("preserve_bg_percent")
        val DEFAULT_VOICE_GENDER = stringPreferencesKey("default_voice_gender")
        val AUTO_DELETE_HOURS = intPreferencesKey("auto_delete_hours")
        val ENABLE_LIP_SYNC = booleanPreferencesKey("enable_lip_sync")
    }

    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.PROCESSING_MODE]?.let { name ->
            ProcessingMode.entries.firstOrNull { it.name == name }
        } ?: ProcessingMode.ON_DEVICE_PLUS_GEMINI

        val voiceGender = prefs[Keys.DEFAULT_VOICE_GENDER]?.let { name ->
            VoiceGender.entries.firstOrNull { it.name == name }
        } ?: VoiceGender.AUTO

        AppPreferences(
            processingMode = mode,
            backendUrl = prefs[Keys.BACKEND_URL].orEmpty(),
            preserveBackgroundAudioPercent = prefs[Keys.PRESERVE_BG_PERCENT] ?: 15,
            defaultVoiceGender = voiceGender,
            autoDeleteTempHours = prefs[Keys.AUTO_DELETE_HOURS] ?: 24,
            enableLipSyncOnServer = prefs[Keys.ENABLE_LIP_SYNC] ?: true,
        )
    }

    suspend fun setProcessingMode(mode: ProcessingMode) {
        context.dataStore.edit { it[Keys.PROCESSING_MODE] = mode.name }
    }

    suspend fun setBackendUrl(url: String) {
        context.dataStore.edit { it[Keys.BACKEND_URL] = url.trim().trimEnd('/') }
    }

    suspend fun setPreserveBackgroundPercent(percent: Int) {
        context.dataStore.edit { it[Keys.PRESERVE_BG_PERCENT] = percent.coerceIn(0, 50) }
    }

    suspend fun setDefaultVoiceGender(gender: VoiceGender) {
        context.dataStore.edit { it[Keys.DEFAULT_VOICE_GENDER] = gender.name }
    }

    suspend fun setAutoDeleteHours(hours: Int) {
        context.dataStore.edit { it[Keys.AUTO_DELETE_HOURS] = hours.coerceIn(1, 168) }
    }

    suspend fun setEnableLipSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_LIP_SYNC] = enabled }
    }
}
