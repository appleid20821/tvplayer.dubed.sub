package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ServerHealthResponse(
    val status: String = "ok",
    val version: String = "1.0.0",
    @Json(name = "ffmpeg_available") val ffmpegAvailable: Boolean = false,
    @Json(name = "active_proxy_streams") val activeProxyStreams: Int = 0,
    @Json(name = "active_dub_sessions") val activeDubSessions: Int = 0,
    @Json(name = "bandwidth_cap_mbps") val bandwidthCapMbps: Int = 300,
    @Json(name = "dubbing_configured") val dubbingConfigured: Boolean = false,
    @Json(name = "stt_provider") val sttProvider: String = "none",
    @Json(name = "tts_provider") val ttsProvider: String = "edge-tts",
    @Json(name = "total_channels") val totalChannels: Int = 0,
    @Json(name = "apk_available") val apkAvailable: Boolean = false,
    @Json(name = "apk_version") val apkVersion: String? = null,
    @Json(name = "apk_download_url") val apkDownloadUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class ChannelDto(
    val id: String,
    val name: String,
    val group: String = "عمومی",
    @Json(name = "logo_url") val logoUrl: String? = null,
    val country: String? = null,
    val language: String? = null,
    @Json(name = "proxy_original_url") val proxyOriginalUrl: String = "",
    @Json(name = "proxy_dub_url_template") val proxyDubUrlTemplate: String = "",
    @Json(name = "dubbing_enabled") val dubbingEnabled: Boolean = false,
    @Json(name = "preferred_voice") val preferredVoice: String = "fa_amir",
    @Json(name = "active_dub_languages") val activeDubLanguages: List<String> = emptyList(),
    @Json(name = "is_live_active") val isLiveActive: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ChannelsResponse(
    val channels: List<ChannelDto> = emptyList(),
    val categories: List<String> = emptyList(),
    val total: Int = 0
)

@JsonClass(generateAdapter = true)
data class DubStartRequest(
    val language: String,
    @Json(name = "voice_gender") val voiceGender: String = "male",
    @Json(name = "voice_id") val voiceId: String? = null,
    @Json(name = "original_volume") val originalVolume: Float = 0.15f
)

@JsonClass(generateAdapter = true)
data class DirectSubtitleStartRequest(
    @Json(name = "stream_url") val streamUrl: String,
    val language: String = "fa"
)

@JsonClass(generateAdapter = true)
data class DirectSubtitleStartResponse(
    @Json(name = "session_key") val sessionKey: String = "",
    val language: String = "fa",
    val status: String = "starting",
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class ToggleChannelDubbingRequest(
    @Json(name = "dubbing_enabled") val dubbingEnabled: Boolean,
    @Json(name = "preferred_voice") val preferredVoice: String? = null
)

@JsonClass(generateAdapter = true)
data class DubStartResponse(
    val status: String = "starting",
    @Json(name = "channel_id") val channelId: String = "",
    val language: String = "fa",
    @Json(name = "stream_url") val streamUrl: String = "",
    @Json(name = "subtitle_poll_url") val subtitlePollUrl: String = "",
    @Json(name = "estimated_latency_sec") val estimatedLatencySec: Int = 6,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class SubtitleCueDto(
    val id: Long = 0L,
    @Json(name = "original_text") val originalText: String = "",
    @Json(name = "translated_text") val translatedText: String = "",
    val language: String = "fa",
    @Json(name = "timestamp_ms") val timestampMs: Long = 0L,
    @Json(name = "audio_url") val audioUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class SubtitlesPollResponse(
    val cues: List<SubtitleCueDto> = emptyList(),
    @Json(name = "dub_active") val dubActive: Boolean = false,
    @Json(name = "worker_status") val workerStatus: String = "idle",
    @Json(name = "status_detail") val statusDetail: String? = null,
    @Json(name = "last_error") val lastError: String? = null
)

@JsonClass(generateAdapter = true)
data class PlaylistDto(
    val id: String,
    val name: String,
    @Json(name = "source_url") val sourceUrl: String? = null,
    @Json(name = "channel_count") val channelCount: Int = 0,
    @Json(name = "updated_at") val updatedAt: String = ""
)

@JsonClass(generateAdapter = true)
data class PlaylistsResponse(
    val playlists: List<PlaylistDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ImportM3uRequest(
    val name: String,
    val url: String? = null,
    @Json(name = "m3u_content") val m3uContent: String? = null
)

@JsonClass(generateAdapter = true)
data class ImportM3uResponse(
    @Json(name = "imported_count") val importedCount: Int = 0,
    @Json(name = "total_channels") val totalChannels: Int = 0,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminLoginRequest(
    val password: String
)

@JsonClass(generateAdapter = true)
data class AdminLoginResponse(
    val token: String = "",
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class AuthUserDto(
    val id: String = "",
    val email: String = "",
    @Json(name = "display_name") val displayName: String = "",
    val role: String = "user"
)

@JsonClass(generateAdapter = true)
data class AuthRegisterRequest(
    val email: String,
    val password: String,
    @Json(name = "display_name") val displayName: String = ""
)

@JsonClass(generateAdapter = true)
data class AuthLoginRequest(
    val email: String,
    val password: String
)

@JsonClass(generateAdapter = true)
data class AuthResponseDto(
    val token: String = "",
    val user: AuthUserDto? = null,
    val message: String = ""
)

enum class UserRole {
    ADMIN,
    USER
}

data class UserAccount(
    val email: String,
    val displayName: String,
    val role: UserRole
) {
    val isAdmin: Boolean get() = role == UserRole.ADMIN
}

data class SavedSshProfile(
    val host: String = "",
    val port: Int = 22,
    val username: String = "root",
    val domain: String = "",
    val installPath: String = "/opt/dubstream",
    val trustedFingerprint: String = ""
)

data class SshDeployRequest(
    val host: String,
    val port: Int = 22,
    val username: String = "root",
    val password: String,
    val domain: String = "",
    val installPath: String = "/opt/dubstream",
    val sttProvider: String = "local",
    val ttsProvider: String = "piper",
    val localWhisperModel: String = "tiny",
    val geminiApiKey: String = "",
    val openaiApiKey: String = "",
    val bandwidthCapMbps: Int = 300,
    val ownerAdminEmail: String = "appleid20821@gmail.com"
)

enum class LocalVoiceOption(val id: String, val labelFa: String, val langCode: String, val gender: String) {
    FA_AMIR("fa_amir", "امیر (فارسی آفلاین)", "fa", "male"),
    FA_GANJI("fa_ganji", "گنجی ادبی (فارسی آفلاین)", "fa", "male"),
    FA_GYRO("fa_gyro", "جیرو (فارسی آفلاین)", "fa", "female"),
    EN_LESSAC("en_lessac", "Lessac (EN)", "en", "female"),
    AR_KAREEM("ar_kareem", "کریم (عربی)", "ar", "male"),
    TR_DFKI("tr_dfki", "DFKI (ترکی)", "tr", "male");

    companion object {
        fun fromId(id: String?): LocalVoiceOption =
            entries.firstOrNull { it.id == id } ?: FA_AMIR
    }
}

data class ChannelItem(
    val id: String,
    val name: String,
    val category: String,
    val logoUrl: String?,
    val country: String?,
    val sourceLanguage: String?,
    val originalStreamUrl: String,
    val dubUrlTemplate: String?,
    val isProxied: Boolean,
    val dubbingEnabled: Boolean = false,
    val preferredVoice: String = "fa_amir",
    val isManualSubtitleOnly: Boolean = false,
    val activeDubLanguages: List<String> = emptyList(),
    val isLiveActive: Boolean = false
)

enum class AudioDubMode {
    ORIGINAL,
    LIVE_DUB
}

enum class DubLanguage(val code: String, val labelFa: String, val nativeShort: String) {
    PERSIAN("fa", "فارسی", "FA"),
    ENGLISH("en", "انگلیسی", "EN"),
    ARABIC("ar", "عربی", "AR"),
    TURKISH("tr", "ترکی", "TR"),
    GERMAN("de", "آلمانی", "DE"),
    FRENCH("fr", "فرانسوی", "FR");

    companion object {
        fun fromCode(code: String): DubLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PERSIAN
    }
}

sealed interface ServerConnectionState {
    data object NotConfigured : ServerConnectionState
    data object Checking : ServerConnectionState
    data class Connected(val health: ServerHealthResponse) : ServerConnectionState
    data class Error(val message: String) : ServerConnectionState
}

data class AppPreferences(
    val serverBaseUrl: String = "",
    val adminToken: String = "",
    val directM3uUrl: String = "",
    val defaultDubLanguage: DubLanguage = DubLanguage.PERSIAN,
    val subtitlesEnabled: Boolean = true,
    val originalAudioDucking: Float = 0.15f,
    val preferredVoiceGender: String = "male",
    val favoriteChannelIds: Set<String> = emptySet(),
    val recentChannelIds: List<String> = emptyList()
)
