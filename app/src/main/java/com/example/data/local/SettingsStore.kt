package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.DubLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dubstream_prefs")

class SettingsStore(private val context: Context) {

    private object Keys {
        val SERVER_BASE_URL = stringPreferencesKey("server_base_url")
        val ADMIN_TOKEN = stringPreferencesKey("admin_token")
        val DIRECT_M3U_URL = stringPreferencesKey("direct_m3u_url")
        val DEFAULT_DUB_LANG = stringPreferencesKey("default_dub_lang")
        val SUBTITLES_ENABLED = booleanPreferencesKey("subtitles_enabled")
        val ORIGINAL_AUDIO_DUCKING = floatPreferencesKey("original_audio_ducking")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val FAVORITE_IDS = stringSetPreferencesKey("favorite_channel_ids")
        val RECENT_IDS = stringPreferencesKey("recent_channel_ids")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            serverBaseUrl = prefs[Keys.SERVER_BASE_URL].orEmpty(),
            adminToken = prefs[Keys.ADMIN_TOKEN].orEmpty(),
            directM3uUrl = prefs[Keys.DIRECT_M3U_URL].orEmpty(),
            defaultDubLanguage = DubLanguage.fromCode(prefs[Keys.DEFAULT_DUB_LANG] ?: "fa"),
            subtitlesEnabled = prefs[Keys.SUBTITLES_ENABLED] ?: true,
            originalAudioDucking = (prefs[Keys.ORIGINAL_AUDIO_DUCKING] ?: 0.15f).coerceIn(0f, 0.5f),
            preferredVoiceGender = prefs[Keys.VOICE_GENDER] ?: "male",
            favoriteChannelIds = prefs[Keys.FAVORITE_IDS] ?: emptySet(),
            recentChannelIds = prefs[Keys.RECENT_IDS]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
        )
    }

    suspend fun saveServerConfig(baseUrl: String, adminToken: String) {
        val normalized = normalizeUrl(baseUrl)
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_BASE_URL] = normalized
            prefs[Keys.ADMIN_TOKEN] = adminToken.trim()
        }
    }

    suspend fun saveAdminToken(token: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ADMIN_TOKEN] = token.trim()
        }
    }

    suspend fun saveDirectM3uUrl(url: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DIRECT_M3U_URL] = url.trim()
        }
    }

    suspend fun updateDubSettings(
        language: DubLanguage? = null,
        subtitlesEnabled: Boolean? = null,
        ducking: Float? = null,
        voiceGender: String? = null
    ) {
        context.dataStore.edit { prefs ->
            language?.let { prefs[Keys.DEFAULT_DUB_LANG] = it.code }
            subtitlesEnabled?.let { prefs[Keys.SUBTITLES_ENABLED] = it }
            ducking?.let { prefs[Keys.ORIGINAL_AUDIO_DUCKING] = it.coerceIn(0f, 0.5f) }
            voiceGender?.let { prefs[Keys.VOICE_GENDER] = it }
        }
    }

    suspend fun toggleFavorite(channelId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_IDS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(channelId)) {
                current.remove(channelId)
            }
            prefs[Keys.FAVORITE_IDS] = current
        }
    }

    suspend fun recordRecentChannel(channelId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_IDS]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && it != channelId }
                ?.toMutableList()
                ?: mutableListOf()
            current.add(0, channelId)
            prefs[Keys.RECENT_IDS] = current.take(12).joinToString(",")
        }
    }

    companion object {
        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }
    }
}
