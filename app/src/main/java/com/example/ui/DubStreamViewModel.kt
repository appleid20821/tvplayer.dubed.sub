package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AuthStore
import com.example.data.local.SettingsStore
import com.example.data.model.AppPreferences
import com.example.data.model.AudioDubMode
import com.example.data.model.ChannelItem
import com.example.data.model.DubLanguage
import com.example.data.model.PlaylistDto
import com.example.data.model.SavedSshProfile
import com.example.data.model.ServerConnectionState
import com.example.data.model.SshDeployRequest
import com.example.data.model.SubtitleCueDto
import com.example.data.model.UserAccount
import com.example.data.model.UserRole
import com.example.data.network.ProxyServerClient
import com.example.data.ssh.LinuxServerDeployer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackSessionState(
    val channel: ChannelItem? = null,
    val audioMode: AudioDubMode = AudioDubMode.ORIGINAL,
    val dubLanguage: DubLanguage = DubLanguage.PERSIAN,
    val activeStreamUrl: String = "",
    val isPreparingDub: Boolean = false,
    val dubStatusMessage: String = "",
    val dubEstimatedLatencySec: Int = 6,
    val subtitlesEnabled: Boolean = true,
    val originalVolumeDucking: Float = 0.15f,
    val voiceGender: String = "male",
    val voiceId: String = "fa_amir",
    val isSubtitleOnlyMode: Boolean = false,
    val latestSubtitle: SubtitleCueDto? = null,
    val recentSubtitles: List<SubtitleCueDto> = emptyList(),
    val workerStatus: String = "idle",
    val errorMessage: String? = null
)

data class SshDeployUiState(
    val isRunning: Boolean = false,
    val logs: List<String> = emptyList(),
    val lastSummary: String? = null,
    val lastSuccess: Boolean? = null
)

data class DubStreamUiState(
    val currentUser: UserAccount? = null,
    val isOwnerClaimed: Boolean = false,
    val isAuthenticating: Boolean = false,
    val authError: String? = null,
    val savedSshProfile: SavedSshProfile = SavedSshProfile(),
    val sshDeploy: SshDeployUiState = SshDeployUiState(),
    val preferences: AppPreferences = AppPreferences(),
    val connectionState: ServerConnectionState = ServerConnectionState.NotConfigured,
    val channels: List<ChannelItem> = emptyList(),
    val playlists: List<PlaylistDto> = emptyList(),
    val isLoadingChannels: Boolean = false,
    val searchQuery: String = "",
    val selectedCategory: String = "همه",
    val playback: PlaybackSessionState = PlaybackSessionState(),
    val actionMessage: String? = null,
    val isImportingM3u: Boolean = false,
    val isLoggingInAdmin: Boolean = false
) {
    val categories: List<String>
        get() = listOf("همه") + channels.map { it.category }.distinct().sorted()

    val filteredChannels: List<ChannelItem>
        get() = channels.filter { ch ->
            val matchesCategory = selectedCategory == "همه" || ch.category == selectedCategory
            val query = searchQuery.trim()
            val matchesQuery = query.isEmpty() ||
                ch.name.contains(query, ignoreCase = true) ||
                ch.category.contains(query, ignoreCase = true)
            matchesCategory && matchesQuery
        }

    val favoriteChannels: List<ChannelItem>
        get() = channels.filter { preferences.favoriteChannelIds.contains(it.id) }

    val dubbingChannels: List<ChannelItem>
        get() = channels.filter { it.dubbingEnabled && !it.isManualSubtitleOnly }

    val manualChannels: List<ChannelItem>
        get() = channels.filter { it.isManualSubtitleOnly }

    val recentChannels: List<ChannelItem>
        get() {
            val map = channels.associateBy { it.id }
            return preferences.recentChannelIds.mapNotNull { map[it] }
        }
}

class DubStreamViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application.applicationContext)
    private val authStore = AuthStore(application.applicationContext)
    private val sshDeployer = LinuxServerDeployer(application.applicationContext)
    val client = ProxyServerClient()

    private val _uiState = MutableStateFlow(DubStreamUiState())
    val uiState: StateFlow<DubStreamUiState> = _uiState.asStateFlow()

    private var subtitlePollJob: Job? = null
    private var initialBootstrapDone = false

    init {
        viewModelScope.launch {
            authStore.authFlow.collectLatest { snap ->
                _uiState.update {
                    it.copy(
                        currentUser = snap.currentUser,
                        isOwnerClaimed = snap.isOwnerClaimed,
                        savedSshProfile = snap.sshProfile
                    )
                }
            }
        }

        viewModelScope.launch {
            settingsStore.preferencesFlow.collectLatest { prefs ->
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs,
                        playback = state.playback.copy(
                            dubLanguage = if (state.playback.channel == null) prefs.defaultDubLanguage else state.playback.dubLanguage,
                            subtitlesEnabled = prefs.subtitlesEnabled,
                            originalVolumeDucking = prefs.originalAudioDucking,
                            voiceGender = prefs.preferredVoiceGender
                        )
                    )
                }
                if (!initialBootstrapDone) {
                    initialBootstrapDone = true
                    if (prefs.serverBaseUrl.isNotBlank()) {
                        refreshFromServer(prefs.serverBaseUrl)
                    } else if (prefs.directM3uUrl.isNotBlank()) {
                        loadDirectM3u(prefs.directM3uUrl, persist = false)
                    }
                }
            }
        }
    }

    // ---------------- Authentication ----------------

    fun clearAuthError() {
        _uiState.update { it.copy(authError = null) }
    }

    fun registerAccount(displayName: String, email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, authError = null) }
            val serverUrl = _uiState.value.preferences.serverBaseUrl

            if (serverUrl.isNotBlank()) {
                val remote = client.registerUser(serverUrl, email, password, displayName)
                if (remote.isSuccess) {
                    val resp = remote.getOrThrow()
                    val role = if (resp.user?.role == "admin" || email.trim().equals(AuthStore.OWNER_ADMIN_EMAIL, ignoreCase = true)) {
                        UserRole.ADMIN
                    } else {
                        UserRole.USER
                    }
                    val account = UserAccount(
                        email = resp.user?.email ?: email.trim().lowercase(),
                        displayName = resp.user?.displayName?.ifBlank { displayName } ?: displayName,
                        role = role
                    )
                    authStore.registerLocal(email, password, account.displayName)
                    authStore.setActiveSession(account)
                    if (role == UserRole.ADMIN && resp.token.isNotBlank()) {
                        settingsStore.saveAdminToken(resp.token)
                    }
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            actionMessage = "حساب کاربری با موفقیت ساخته شد."
                        )
                    }
                    return@launch
                }
            }

            // Local salted PBKDF2 registration (works before server is deployed)
            authStore.registerLocal(email, password, displayName).fold(
                onSuccess = { acc ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            actionMessage = if (acc.isAdmin) {
                                "خوش آمدید مدیر سیستم! از تب «مدیریت» سرور را خودکار نصب کنید."
                            } else {
                                "ثبت‌نام با موفقیت انجام شد."
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            authError = err.message ?: "خطا در ثبت‌نام"
                        )
                    }
                }
            )
        }
    }

    fun loginAccount(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, authError = null) }
            val serverUrl = _uiState.value.preferences.serverBaseUrl

            if (serverUrl.isNotBlank()) {
                val remote = client.loginUser(serverUrl, email, password)
                if (remote.isSuccess) {
                    val resp = remote.getOrThrow()
                    val role = if (resp.user?.role == "admin" || email.trim().equals(AuthStore.OWNER_ADMIN_EMAIL, ignoreCase = true)) {
                        UserRole.ADMIN
                    } else {
                        UserRole.USER
                    }
                    val account = UserAccount(
                        email = resp.user?.email ?: email.trim().lowercase(),
                        displayName = resp.user?.displayName.orEmpty().ifBlank { email.substringBefore("@") },
                        role = role
                    )
                    authStore.setActiveSession(account)
                    if (role == UserRole.ADMIN && resp.token.isNotBlank()) {
                        settingsStore.saveAdminToken(resp.token)
                    }
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            actionMessage = "ورود موفق به DubStream"
                        )
                    }
                    return@launch
                }
            }

            authStore.loginLocal(email, password).fold(
                onSuccess = { acc ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            actionMessage = if (acc.isAdmin) "خوش آمدید مدیر سیستم" else "ورود موفق"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            authError = err.message ?: "ورود ناموفق بود"
                        )
                    }
                }
            )
        }
    }

    fun logoutAccount() {
        viewModelScope.launch {
            stopSubtitlePolling()
            authStore.logout()
            settingsStore.saveAdminToken("")
            _uiState.update { it.copy(actionMessage = "از حساب کاربری خارج شدید.") }
        }
    }

    // ---------------- SSH Auto-Deploy & Update ----------------

    fun clearDeployLogs() {
        _uiState.update { it.copy(sshDeploy = SshDeployUiState()) }
    }

    fun resetSshTrustedFingerprint() {
        viewModelScope.launch {
            authStore.clearTrustedFingerprint()
            _uiState.update {
                it.copy(
                    actionMessage = "اثر انگشت SSH قبلی پاک شد. اکنون می‌توانید دوباره به سرور متصل شوید."
                )
            }
        }
    }

    fun runFullServerInstall(request: SshDeployRequest) {
        executeSshTask(request) { trustedFp, onLog ->
            sshDeployer.deployFullInstall(request, trustedFp, onLog)
        }
    }

    fun runQuickServerUpdate(request: SshDeployRequest) {
        executeSshTask(request) { trustedFp, onLog ->
            sshDeployer.updateExistingServer(request, trustedFp, onLog)
        }
    }

    fun runSshDiagnostic(request: SshDeployRequest) {
        executeSshTask(request, autoConnectResult = false) { trustedFp, onLog ->
            sshDeployer.checkRemoteStatus(request, trustedFp, onLog)
        }
    }

    private fun executeSshTask(
        request: SshDeployRequest,
        autoConnectResult: Boolean = true,
        block: suspend (trustedFingerprint: String, onLog: (String) -> Unit) -> com.example.data.ssh.SshDeployResult
    ) {
        if (_uiState.value.sshDeploy.isRunning) return
        viewModelScope.launch {
            val prevProfile = _uiState.value.savedSshProfile
            val trustedFp = if (prevProfile.host.equals(request.host.trim(), ignoreCase = true)) {
                prevProfile.trustedFingerprint
            } else {
                ""
            }
            authStore.saveSshProfile(
                SavedSshProfile(
                    host = request.host,
                    port = request.port,
                    username = request.username,
                    domain = request.domain,
                    installPath = request.installPath,
                    trustedFingerprint = trustedFp
                )
            )
            _uiState.update {
                it.copy(
                    sshDeploy = SshDeployUiState(
                        isRunning = true,
                        logs = listOf("شروع عملیات خودکار روی ${request.host}…")
                    )
                )
            }

            val result = block(trustedFp) { line ->
                _uiState.update { state ->
                    state.copy(
                        sshDeploy = state.sshDeploy.copy(
                            logs = (state.sshDeploy.logs + line).takeLast(160)
                        )
                    )
                }
            }

            if (result.hostFingerprint.isNotBlank()) {
                authStore.saveTrustedFingerprint(result.hostFingerprint)
            }

            _uiState.update { state ->
                state.copy(
                    sshDeploy = state.sshDeploy.copy(
                        isRunning = false,
                        lastSummary = result.summary,
                        lastSuccess = result.success
                    ),
                    actionMessage = result.summary
                )
            }

            if (result.success && autoConnectResult && result.publicServerUrl.isNotBlank()) {
                saveAndTestServer(result.publicServerUrl, _uiState.value.preferences.adminToken)
            }
        }
    }

    // ---------------- Channels, Playlists & Playback ----------------

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    fun toggleFavorite(channelId: String) {
        viewModelScope.launch {
            settingsStore.toggleFavorite(channelId)
        }
    }

    fun saveAndTestServer(rawUrl: String, adminToken: String) {
        val normalized = SettingsStore.normalizeUrl(rawUrl)
        viewModelScope.launch {
            settingsStore.saveServerConfig(normalized, adminToken)
            if (normalized.isBlank()) {
                _uiState.update {
                    it.copy(
                        connectionState = ServerConnectionState.NotConfigured,
                        channels = emptyList(),
                        playlists = emptyList(),
                        actionMessage = "آدرس سرور پاک شد."
                    )
                }
                return@launch
            }
            refreshFromServer(normalized)
        }
    }

    fun refreshAll() {
        val prefs = _uiState.value.preferences
        if (prefs.serverBaseUrl.isNotBlank()) {
            refreshFromServer(prefs.serverBaseUrl)
        } else if (prefs.directM3uUrl.isNotBlank()) {
            loadDirectM3u(prefs.directM3uUrl, persist = false)
        }
    }

    private fun refreshFromServer(baseUrl: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionState = ServerConnectionState.Checking,
                    isLoadingChannels = true
                )
            }
            val healthResult = client.fetchHealth(baseUrl)
            healthResult.fold(
                onSuccess = { health ->
                    val channelsResult = client.fetchChannels(baseUrl)
                    val playlistsResult = client.fetchPlaylists(baseUrl)
                    _uiState.update { state ->
                        val manualKept = state.channels.filter { it.isManualSubtitleOnly }
                        val serverChannels = channelsResult.getOrElse { state.channels.filter { !it.isManualSubtitleOnly } }
                        state.copy(
                            connectionState = ServerConnectionState.Connected(health),
                            channels = serverChannels + manualKept,
                            playlists = playlistsResult.getOrNull()?.playlists ?: emptyList(),
                            isLoadingChannels = false,
                            actionMessage = "متصل به سرور پراکسی (${health.totalChannels} کانال)"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            connectionState = ServerConnectionState.Error(
                                err.message ?: "خطا در برقراری ارتباط با سرور لینوکس"
                            ),
                            isLoadingChannels = false
                        )
                    }
                }
            )
        }
    }

    fun loginAdmin(password: String) {
        val baseUrl = _uiState.value.preferences.serverBaseUrl
        if (baseUrl.isBlank()) {
            _uiState.update { it.copy(actionMessage = "ابتدا آدرس سرور لینوکس را وارد کنید.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoggingInAdmin = true) }
            client.adminLogin(baseUrl, password).fold(
                onSuccess = { resp ->
                    if (resp.token.isNotBlank()) {
                        settingsStore.saveAdminToken(resp.token)
                        _uiState.update {
                            it.copy(
                                isLoggingInAdmin = false,
                                actionMessage = "ورود مدیریت سرور با موفقیت انجام شد."
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoggingInAdmin = false,
                                actionMessage = resp.message.ifBlank { "توکن معتبر دریافت نشد." }
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoggingInAdmin = false,
                            actionMessage = err.message ?: "خطای ورود مدیریت"
                        )
                    }
                }
            )
        }
    }

    fun importM3uToServer(playlistName: String, m3uUrl: String) {
        val prefs = _uiState.value.preferences
        if (prefs.serverBaseUrl.isBlank()) {
            _uiState.update { it.copy(actionMessage = "ابتدا به سرور پراکسی لینوکس متصل شوید.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingM3u = true) }
            client.importM3uToServer(
                baseUrl = prefs.serverBaseUrl,
                adminToken = prefs.adminToken,
                name = playlistName,
                m3uUrl = m3uUrl
            ).fold(
                onSuccess = { resp ->
                    _uiState.update {
                        it.copy(
                            isImportingM3u = false,
                            actionMessage = "${resp.importedCount} کانال با موفقیت در سرور ذخیره شد."
                        )
                    }
                    refreshFromServer(prefs.serverBaseUrl)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isImportingM3u = false,
                            actionMessage = err.message ?: "خطا در افزودن لیست M3U به سرور"
                        )
                    }
                }
            )
        }
    }

    fun loadDirectM3u(url: String, persist: Boolean = true) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingChannels = true) }
            if (persist) {
                settingsStore.saveDirectM3uUrl(trimmed)
            }
            client.fetchDirectM3u(trimmed).fold(
                onSuccess = { parsedChannels ->
                    val tagged = parsedChannels.map { it.copy(dubbingEnabled = false, isManualSubtitleOnly = true) }
                    _uiState.update { state ->
                        val serverKept = state.channels.filter { !it.isManualSubtitleOnly }
                        state.copy(
                            channels = serverKept + tagged,
                            isLoadingChannels = false,
                            selectedCategory = "همه",
                            actionMessage = "${tagged.size} کانال دستی (حالت فقط زیرنویس) بارگذاری شد."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingChannels = false,
                            actionMessage = err.message ?: "بارگذاری M3U ناموفق بود."
                        )
                    }
                }
            )
        }
    }

    fun addManualSubtitleChannel(name: String, streamUrl: String) {
        val cleanUrl = streamUrl.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            _uiState.update { it.copy(actionMessage = "لینک استریم باید با http:// یا https:// شروع شود.") }
            return
        }
        val cleanName = name.trim().ifBlank { "کانال دستی" }
        val newId = "manual_" + cleanUrl.hashCode().toUInt().toString(16)
        val newChannel = ChannelItem(
            id = newId,
            name = cleanName,
            category = "کانال دستی (زیرنویس)",
            logoUrl = null,
            country = null,
            sourceLanguage = null,
            originalStreamUrl = cleanUrl,
            dubUrlTemplate = null,
            isProxied = false,
            dubbingEnabled = false,
            isManualSubtitleOnly = true
        )
        _uiState.update { state ->
            val filtered = state.channels.filterNot { it.id == newId }
            state.copy(
                channels = filtered + newChannel,
                actionMessage = "کانال «$cleanName» در حالت فقط زیرنویس اضافه شد."
            )
        }
    }

    fun toggleServerChannelDubbing(channelId: String, enabled: Boolean, preferredVoice: String? = null) {
        val prefs = _uiState.value.preferences
        if (prefs.serverBaseUrl.isBlank()) {
            _uiState.update { it.copy(actionMessage = "ابتدا سرور پراکسی را متصل کنید.") }
            return
        }
        viewModelScope.launch {
            client.toggleChannelDubbing(
                baseUrl = prefs.serverBaseUrl,
                adminToken = prefs.adminToken,
                channelId = channelId,
                enabled = enabled,
                preferredVoice = preferredVoice
            ).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            channels = state.channels.map { ch ->
                                if (ch.id == channelId) {
                                    ch.copy(
                                        dubbingEnabled = enabled,
                                        preferredVoice = preferredVoice ?: ch.preferredVoice
                                    )
                                } else ch
                            },
                            actionMessage = if (enabled) {
                                "کانال به بخش «دوبله همزمان» اضافه شد."
                            } else {
                                "کانال از بخش «دوبله همزمان» حذف شد."
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(actionMessage = err.message ?: "خطا در تغییر وضعیت دوبله کانال") }
                }
            )
        }
    }

    fun selectLocalVoice(voiceId: String) {
        val opt = com.example.data.model.LocalVoiceOption.fromId(voiceId)
        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    voiceId = opt.id,
                    voiceGender = opt.gender
                )
            )
        }
        if (_uiState.value.playback.audioMode == AudioDubMode.LIVE_DUB) {
            val pb = _uiState.value.playback
            startDubbingForCurrentChannel(pb.dubLanguage, opt.gender, pb.originalVolumeDucking, opt.id)
        }
    }

    fun openChannel(channelId: String, startInDubMode: Boolean = false) {
        val channel = _uiState.value.channels.firstOrNull { it.id == channelId } ?: return
        stopSubtitlePolling()
        viewModelScope.launch {
            settingsStore.recordRecentChannel(channel.id)
        }
        val prefs = _uiState.value.preferences
        val subtitleOnly = channel.isManualSubtitleOnly || !channel.dubbingEnabled
        _uiState.update {
            it.copy(
                playback = PlaybackSessionState(
                    channel = channel,
                    audioMode = AudioDubMode.ORIGINAL,
                    dubLanguage = prefs.defaultDubLanguage,
                    activeStreamUrl = channel.originalStreamUrl,
                    isPreparingDub = false,
                    dubStatusMessage = when {
                        channel.isManualSubtitleOnly -> "کانال دستی — حالت فقط زیرنویس زنده (بدون دوبله صوتی)"
                        channel.dubbingEnabled -> "آماده دوبله همزمان لوکال (بدون نیاز به API Key)"
                        else -> "پخش صدای اصلی از سرور پراکسی (فقط زیرنویس)"
                    },
                    subtitlesEnabled = prefs.subtitlesEnabled,
                    originalVolumeDucking = prefs.originalAudioDucking,
                    voiceGender = prefs.preferredVoiceGender,
                    voiceId = channel.preferredVoice.ifBlank { "fa_amir" },
                    isSubtitleOnlyMode = subtitleOnly
                )
            )
        }

        if (startInDubMode && channel.dubbingEnabled && !channel.isManualSubtitleOnly) {
            setAudioMode(AudioDubMode.LIVE_DUB)
        } else if (subtitleOnly && prefs.subtitlesEnabled && prefs.serverBaseUrl.isNotBlank()) {
            startDirectSubtitleSession(channel.originalStreamUrl, prefs.defaultDubLanguage)
        }
    }

    fun setAudioMode(mode: AudioDubMode) {
        val playback = _uiState.value.playback
        val channel = playback.channel ?: return

        if (mode == AudioDubMode.ORIGINAL) {
            stopSubtitlePolling()
            _uiState.update {
                it.copy(
                    playback = it.playback.copy(
                        audioMode = AudioDubMode.ORIGINAL,
                        activeStreamUrl = channel.originalStreamUrl,
                        isPreparingDub = false,
                        dubStatusMessage = if (channel.isProxied) "پخش صدای اصلی از سرور پراکسی" else "پخش کانال دستی (فقط زیرنویس)",
                        latestSubtitle = null,
                        errorMessage = null
                    )
                )
            }
            return
        }

        if (channel.isManualSubtitleOnly || !channel.dubbingEnabled) {
            _uiState.update {
                it.copy(
                    actionMessage = "دوبله صوتی همزمان فقط برای کانال‌های فعال در بخش «دوبله زنده» مجاز است؛ این کانال در حالت فقط زیرنویس است."
                )
            }
            return
        }

        if (!channel.isProxied || _uiState.value.preferences.serverBaseUrl.isBlank()) {
            _uiState.update {
                it.copy(
                    actionMessage = "ابتدا سرور پراکسی لینوکس را در منوی مدیریت راه‌اندازی کنید."
                )
            }
            return
        }

        startDubbingForCurrentChannel(
            language = playback.dubLanguage,
            voiceGender = playback.voiceGender,
            ducking = playback.originalVolumeDucking,
            voiceId = playback.voiceId
        )
    }

    fun selectDubLanguage(language: DubLanguage) {
        viewModelScope.launch {
            settingsStore.updateDubSettings(language = language)
        }
        _uiState.update {
            it.copy(playback = it.playback.copy(dubLanguage = language))
        }
        val pb = _uiState.value.playback
        if (pb.audioMode == AudioDubMode.LIVE_DUB) {
            startDubbingForCurrentChannel(language, pb.voiceGender, pb.originalVolumeDucking, pb.voiceId)
        } else if (pb.isSubtitleOnlyMode && pb.subtitlesEnabled && pb.channel != null && _uiState.value.preferences.serverBaseUrl.isNotBlank()) {
            startDirectSubtitleSession(pb.channel.originalStreamUrl, language)
        }
    }

    fun updateSubtitlesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateDubSettings(subtitlesEnabled = enabled)
        }
        _uiState.update {
            it.copy(playback = it.playback.copy(subtitlesEnabled = enabled))
        }
        val pb = _uiState.value.playback
        if (pb.isSubtitleOnlyMode && pb.channel != null) {
            if (enabled && _uiState.value.preferences.serverBaseUrl.isNotBlank()) {
                startDirectSubtitleSession(pb.channel.originalStreamUrl, pb.dubLanguage)
            } else if (!enabled) {
                stopSubtitlePolling()
            }
        }
    }

    fun updateOriginalDucking(volume: Float) {
        val clamped = volume.coerceIn(0f, 0.5f)
        viewModelScope.launch {
            settingsStore.updateDubSettings(ducking = clamped)
        }
        _uiState.update {
            it.copy(playback = it.playback.copy(originalVolumeDucking = clamped))
        }
    }

    fun updateVoiceGender(gender: String) {
        viewModelScope.launch {
            settingsStore.updateDubSettings(voiceGender = gender)
        }
        _uiState.update {
            it.copy(playback = it.playback.copy(voiceGender = gender))
        }
        if (_uiState.value.playback.audioMode == AudioDubMode.LIVE_DUB) {
            val pb = _uiState.value.playback
            startDubbingForCurrentChannel(pb.dubLanguage, gender, pb.originalVolumeDucking, pb.voiceId)
        }
    }

    fun applyDubbingMixChanges() {
        // Background volume ducking is applied immediately on ExoPlayer without restarting the live stream.
    }

    private fun startDirectSubtitleSession(streamUrl: String, language: DubLanguage) {
        val baseUrl = _uiState.value.preferences.serverBaseUrl
        if (baseUrl.isBlank()) return
        stopSubtitlePolling()
        subtitlePollJob = viewModelScope.launch {
            client.startDirectSubtitles(baseUrl, streamUrl, language.code).onSuccess { startResp ->
                _uiState.update {
                    it.copy(
                        playback = it.playback.copy(
                            dubStatusMessage = startResp.message.ifBlank { "زیرنویس زنده (${language.labelFa}) فعال شد" }
                        )
                    )
                }
                while (isActive) {
                    client.pollDirectSubtitles(baseUrl, startResp.sessionKey).onSuccess { resp ->
                        _uiState.update { state ->
                            state.copy(
                                playback = state.playback.copy(
                                    latestSubtitle = resp.cues.lastOrNull(),
                                    recentSubtitles = resp.cues.takeLast(6),
                                    workerStatus = resp.workerStatus
                                )
                            )
                        }
                    }
                    delay(2400L)
                }
            }
        }
    }

    private fun startDubbingForCurrentChannel(
        language: DubLanguage,
        voiceGender: String,
        ducking: Float,
        voiceId: String? = null
    ) {
        val baseUrl = _uiState.value.preferences.serverBaseUrl
        val channel = _uiState.value.playback.channel ?: return

        stopSubtitlePolling()
        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    audioMode = AudioDubMode.LIVE_DUB,
                    dubLanguage = language,
                    isPreparingDub = true,
                    dubStatusMessage = "در حال راه‌اندازی دوبله زنده لوکال (${language.labelFa}) روی سرور…",
                    errorMessage = null
                )
            )
        }

        viewModelScope.launch {
            client.startLiveDub(
                baseUrl = baseUrl,
                channelId = channel.id,
                languageCode = language.code,
                voiceGender = voiceGender,
                originalVolume = ducking,
                voiceId = voiceId
            ).fold(
                onSuccess = { resp ->
                    _uiState.update {
                        it.copy(
                            playback = it.playback.copy(
                                activeStreamUrl = resp.streamUrl,
                                isPreparingDub = false,
                                dubEstimatedLatencySec = resp.estimatedLatencySec,
                                dubStatusMessage = resp.message.ifBlank {
                                    "دوبله زنده ${language.labelFa} فعال شد (تأخیر تقریبی ${resp.estimatedLatencySec} ثانیه)"
                                },
                                errorMessage = null
                            )
                        )
                    }
                    startSubtitlePolling(baseUrl, channel.id, language.code)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            playback = it.playback.copy(
                                isPreparingDub = false,
                                errorMessage = err.message ?: "خطا در فعال‌سازی دوبله زنده روی سرور"
                            )
                        )
                    }
                }
            )
        }
    }

    private fun startSubtitlePolling(baseUrl: String, channelId: String, langCode: String) {
        subtitlePollJob?.cancel()
        val cleanBase = baseUrl.trimEnd('/')
        subtitlePollJob = viewModelScope.launch {
            while (isActive) {
                client.pollSubtitles(baseUrl, channelId, langCode).onSuccess { resp ->
                    val resolvedCues = resp.cues.map { cue ->
                        if (cue.audioUrl.startsWith("/")) {
                            cue.copy(audioUrl = "$cleanBase${cue.audioUrl}")
                        } else {
                            cue
                        }
                    }
                    _uiState.update { state ->
                        state.copy(
                            playback = state.playback.copy(
                                latestSubtitle = resolvedCues.lastOrNull(),
                                recentSubtitles = resolvedCues.takeLast(8),
                                workerStatus = resp.workerStatus,
                                dubStatusMessage = resp.statusDetail?.takeIf { it.isNotBlank() }
                                    ?: state.playback.dubStatusMessage
                            )
                        )
                    }
                }
                delay(1500L)
            }
        }
    }

    fun stopPlaybackSession() {
        stopSubtitlePolling()
    }

    private fun stopSubtitlePolling() {
        subtitlePollJob?.cancel()
        subtitlePollJob = null
    }

    override fun onCleared() {
        stopSubtitlePolling()
        super.onCleared()
    }
}
