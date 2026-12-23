package com.example.data.network

import com.example.data.model.AdminLoginRequest
import com.example.data.model.AdminLoginResponse
import com.example.data.model.ChannelItem
import com.example.data.model.ChannelsResponse
import com.example.data.model.DubStartRequest
import com.example.data.model.DubStartResponse
import com.example.data.model.ImportM3uRequest
import com.example.data.model.ImportM3uResponse
import com.example.data.model.PlaylistsResponse
import com.example.data.model.ServerHealthResponse
import com.example.data.model.SubtitlesPollResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ProxyServerClient {

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchHealth(baseUrl: String): Result<ServerHealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${baseUrl.trimEnd('/')}/api/health"
            val request = Request.Builder().url(url).get().build()
            executeJson(request, ServerHealthResponse::class.java)
        }
    }

    suspend fun fetchChannels(baseUrl: String): Result<List<ChannelItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val request = Request.Builder().url("$normalizedBase/api/channels").get().build()
            val response = executeJson(request, ChannelsResponse::class.java)
            response.channels.map { dto ->
                val resolvedOriginal = resolveUrl(normalizedBase, dto.proxyOriginalUrl)
                val resolvedDubTemplate = dto.proxyDubUrlTemplate
                    .takeIf { it.isNotBlank() }
                    ?.let { resolveUrl(normalizedBase, it) }
                ChannelItem(
                    id = dto.id,
                    name = dto.name,
                    category = dto.group.ifBlank { "عمومی" },
                    logoUrl = dto.logoUrl?.takeIf { it.isNotBlank() }?.let { resolveUrl(normalizedBase, it) },
                    country = dto.country,
                    sourceLanguage = dto.language,
                    originalStreamUrl = resolvedOriginal,
                    dubUrlTemplate = resolvedDubTemplate,
                    isProxied = true,
                    dubbingEnabled = dto.dubbingEnabled,
                    preferredVoice = dto.preferredVoice.ifBlank { "fa_amir" },
                    isManualSubtitleOnly = false,
                    activeDubLanguages = dto.activeDubLanguages,
                    isLiveActive = dto.isLiveActive
                )
            }
        }
    }

    suspend fun startLiveDub(
        baseUrl: String,
        channelId: String,
        languageCode: String,
        voiceGender: String,
        originalVolume: Float,
        voiceId: String? = null
    ): Result<DubStartResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val encodedId = URLEncoder.encode(channelId, "UTF-8")
            val payload = moshi.adapter(DubStartRequest::class.java).toJson(
                DubStartRequest(
                    language = languageCode,
                    voiceGender = voiceGender,
                    voiceId = voiceId,
                    originalVolume = originalVolume
                )
            )
            val request = Request.Builder()
                .url("$normalizedBase/api/channels/$encodedId/dub/start")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            val raw = executeJson(request, DubStartResponse::class.java)
            raw.copy(
                streamUrl = resolveUrl(normalizedBase, raw.streamUrl),
                subtitlePollUrl = resolveUrl(normalizedBase, raw.subtitlePollUrl)
            )
        }
    }

    suspend fun pollSubtitles(
        baseUrl: String,
        channelId: String,
        languageCode: String
    ): Result<SubtitlesPollResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val encodedId = URLEncoder.encode(channelId, "UTF-8")
            val encodedLang = URLEncoder.encode(languageCode, "UTF-8")
            val request = Request.Builder()
                .url("$normalizedBase/api/channels/$encodedId/subtitles?lang=$encodedLang")
                .get()
                .build()
            executeJson(request, SubtitlesPollResponse::class.java)
        }
    }

    suspend fun startDirectSubtitles(
        baseUrl: String,
        streamUrl: String,
        languageCode: String
    ): Result<com.example.data.model.DirectSubtitleStartResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val payload = moshi.adapter(com.example.data.model.DirectSubtitleStartRequest::class.java).toJson(
                com.example.data.model.DirectSubtitleStartRequest(
                    streamUrl = streamUrl.trim(),
                    language = languageCode
                )
            )
            val request = Request.Builder()
                .url("$normalizedBase/api/subtitles/direct/start")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            executeJson(request, com.example.data.model.DirectSubtitleStartResponse::class.java)
        }
    }

    suspend fun pollDirectSubtitles(
        baseUrl: String,
        sessionKey: String
    ): Result<SubtitlesPollResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val encodedKey = URLEncoder.encode(sessionKey, "UTF-8")
            val request = Request.Builder()
                .url("$normalizedBase/api/subtitles/direct/$encodedKey")
                .get()
                .build()
            executeJson(request, SubtitlesPollResponse::class.java)
        }
    }

    suspend fun toggleChannelDubbing(
        baseUrl: String,
        adminToken: String,
        channelId: String,
        enabled: Boolean,
        preferredVoice: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val encodedId = URLEncoder.encode(channelId, "UTF-8")
            val payload = moshi.adapter(com.example.data.model.ToggleChannelDubbingRequest::class.java).toJson(
                com.example.data.model.ToggleChannelDubbingRequest(
                    dubbingEnabled = enabled,
                    preferredVoice = preferredVoice
                )
            )
            val reqBuilder = Request.Builder()
                .url("$normalizedBase/api/admin/channels/$encodedId/dubbing")
                .patch(payload.toRequestBody(jsonMediaType))
            if (adminToken.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $adminToken")
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val detail = extractErrorDetail(resp.body?.string().orEmpty())
                    throw IOException(detail ?: "خطا در تغییر وضعیت دوبله کانال (${resp.code})")
                }
            }
        }
    }

    suspend fun fetchPlaylists(baseUrl: String): Result<PlaylistsResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val request = Request.Builder().url("$normalizedBase/api/playlists").get().build()
            executeJson(request, PlaylistsResponse::class.java)
        }
    }

    suspend fun adminLogin(baseUrl: String, password: String): Result<AdminLoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val payload = moshi.adapter(AdminLoginRequest::class.java).toJson(AdminLoginRequest(password))
            val request = Request.Builder()
                .url("$normalizedBase/api/admin/login")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            executeJson(request, AdminLoginResponse::class.java)
        }
    }

    suspend fun registerUser(
        baseUrl: String,
        email: String,
        password: String,
        displayName: String
    ): Result<com.example.data.model.AuthResponseDto> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val payload = moshi.adapter(com.example.data.model.AuthRegisterRequest::class.java).toJson(
                com.example.data.model.AuthRegisterRequest(
                    email = email.trim(),
                    password = password,
                    displayName = displayName.trim()
                )
            )
            val request = Request.Builder()
                .url("$normalizedBase/api/auth/register")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            executeJson(request, com.example.data.model.AuthResponseDto::class.java)
        }
    }

    suspend fun loginUser(
        baseUrl: String,
        email: String,
        password: String
    ): Result<com.example.data.model.AuthResponseDto> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val payload = moshi.adapter(com.example.data.model.AuthLoginRequest::class.java).toJson(
                com.example.data.model.AuthLoginRequest(email = email.trim(), password = password)
            )
            val request = Request.Builder()
                .url("$normalizedBase/api/auth/login")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            executeJson(request, com.example.data.model.AuthResponseDto::class.java)
        }
    }

    suspend fun importM3uToServer(
        baseUrl: String,
        adminToken: String,
        name: String,
        m3uUrl: String
    ): Result<ImportM3uResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBase = baseUrl.trimEnd('/')
            val payload = moshi.adapter(ImportM3uRequest::class.java).toJson(
                ImportM3uRequest(name = name.ifBlank { "لیست M3U" }, url = m3uUrl.trim())
            )
            val reqBuilder = Request.Builder()
                .url("$normalizedBase/api/admin/playlists/import")
                .post(payload.toRequestBody(jsonMediaType))
            if (adminToken.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $adminToken")
            }
            executeJson(reqBuilder.build(), ImportM3uResponse::class.java)
        }
    }

    suspend fun fetchDirectM3u(url: String): Result<List<ChannelItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(url.trim())
                .header("User-Agent", "DubStream-Android/1.0")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("خطای دریافت M3U (کد ${response.code})")
                }
                val body = response.body?.string().orEmpty()
                val parsed = M3uParser.parse(body)
                if (parsed.isEmpty()) {
                    throw IOException("هیچ کانال معتبری در فایل M3U پیدا نشد.")
                }
                parsed
            }
        }
    }

    private fun <T> executeJson(request: Request, clazz: Class<T>): T {
        okHttpClient.newCall(request).execute().use { response ->
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = extractErrorDetail(bodyString)
                throw IOException(detail ?: "خطای سرور (کد ${response.code})")
            }
            val adapter = moshi.adapter(clazz)
            return adapter.fromJson(bodyString)
                ?: throw IOException("پاسخ سرور قابل خواندن نیست.")
        }
    }

    private fun extractErrorDetail(body: String): String? {
        if (body.isBlank()) return null
        val regex = Regex(""""detail"\s*:\s*"([^"]+)"""")
        return regex.find(body)?.groupValues?.getOrNull(1)
    }

    private fun resolveUrl(baseUrl: String, pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://", ignoreCase = true) ||
            pathOrUrl.startsWith("https://", ignoreCase = true)
        ) {
            return pathOrUrl
        }
        val cleanPath = if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"
        return "$baseUrl$cleanPath"
    }
}
