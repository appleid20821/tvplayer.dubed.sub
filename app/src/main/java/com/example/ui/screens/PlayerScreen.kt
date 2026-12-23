package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.AudioDubMode
import com.example.data.model.DubLanguage
import com.example.data.model.LocalVoiceOption
import com.example.ui.PlaybackSessionState
import com.example.ui.components.AudioModeSwitchBar
import com.example.ui.components.DubLanguageSelectorRow
import com.example.ui.components.LivePulseBadge
import com.example.ui.theme.BroadcastAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalGreen
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    playback: PlaybackSessionState,
    isFavorite: Boolean,
    okHttpClient: OkHttpClient,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectAudioMode: (AudioDubMode) -> Unit,
    onSelectDubLanguage: (DubLanguage) -> Unit,
    onToggleSubtitles: (Boolean) -> Unit,
    onDuckingChange: (Float) -> Unit,
    onApplyMix: () -> Unit,
    onVoiceGenderChange: (String) -> Unit,
    onSelectLocalVoice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    var isFullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var videoResolution by remember { mutableStateOf("") }
    var playerError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }

    val exoPlayer = remember(context) {
        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("DubStream-Android/1.3")
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build().apply {
                playWhenReady = true
            }
    }

    val dubAudioPlayer = remember(context) {
        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("DubStream-Android/1.3")
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build().apply {
                playWhenReady = true
            }
    }
    var lastQueuedDubCueId by remember(playback.channel?.id, playback.audioMode, playback.dubLanguage) {
        mutableStateOf(0L)
    }

    // Keep screen awake & restore orientation cleanly on exit
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(isFullscreen) {
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onBack()
        }
    }

    // Bind player listener
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playerError = null
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoResolution = "${size.width}×${size.height}"
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = "خطای پخش استریم (${error.errorCodeName}) — ممکن است سرور در حال آماده‌سازی سگمنت‌های HLS باشد."
            }
        }
        exoPlayer.addListener(listener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    exoPlayer.pause()
                    dubAudioPlayer.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (isPlaying) exoPlayer.play()
                    if (playback.audioMode == AudioDubMode.LIVE_DUB) dubAudioPlayer.play()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            dubAudioPlayer.release()
        }
    }

    // Update stream URL whenever activeStreamUrl or reloadNonce changes
    var lastLoadedUrl by remember { mutableStateOf("") }
    var lastReloadNonce by remember { mutableStateOf(-1) }
    LaunchedEffect(playback.activeStreamUrl, reloadNonce) {
        val streamUrl = playback.activeStreamUrl
        if (streamUrl.isNotBlank() && (streamUrl != lastLoadedUrl || reloadNonce != lastReloadNonce)) {
            lastLoadedUrl = streamUrl
            lastReloadNonce = reloadNonce
            playerError = null
            isBuffering = true
            val mediaItem = MediaItem.Builder()
                .setUri(streamUrl)
                .build()
            exoPlayer.setMediaItem(mediaItem)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    // Instant volume ducking for live dubbing without reloading video
    LaunchedEffect(isMuted, playback.audioMode, playback.originalVolumeDucking) {
        exoPlayer.volume = when {
            isMuted -> 0f
            playback.audioMode == AudioDubMode.LIVE_DUB -> playback.originalVolumeDucking.coerceIn(0f, 1f)
            else -> 1f
        }
        dubAudioPlayer.volume = if (isMuted) 0f else 1f
        if (playback.audioMode != AudioDubMode.LIVE_DUB) {
            dubAudioPlayer.stop()
            dubAudioPlayer.clearMediaItems()
        }
    }

    // Queue newly synthesized server dubbing audio clips seamlessly
    LaunchedEffect(playback.recentSubtitles, playback.audioMode) {
        if (playback.audioMode != AudioDubMode.LIVE_DUB) return@LaunchedEffect
        val cuesWithAudio = playback.recentSubtitles.filter { it.audioUrl.isNotBlank() }
        if (cuesWithAudio.isEmpty()) return@LaunchedEffect
        if (lastQueuedDubCueId == 0L && cuesWithAudio.size > 1) {
            lastQueuedDubCueId = cuesWithAudio[cuesWithAudio.size - 2].id
        }
        val newCues = cuesWithAudio.filter { it.id > lastQueuedDubCueId }
        if (newCues.isNotEmpty()) {
            // Trim stale queued items so dubbed voice stays close to live video
            val remaining = dubAudioPlayer.mediaItemCount - dubAudioPlayer.currentMediaItemIndex
            if (remaining > 3) {
                dubAudioPlayer.clearMediaItems()
            }
            newCues.takeLast(2).forEach { cue ->
                dubAudioPlayer.addMediaItem(MediaItem.fromUri(cue.audioUrl))
                lastQueuedDubCueId = cue.id
            }
            if (dubAudioPlayer.playbackState == Player.STATE_IDLE || dubAudioPlayer.playbackState == Player.STATE_ENDED) {
                dubAudioPlayer.prepare()
            }
            dubAudioPlayer.playWhenReady = true
        }
    }

    val channel = playback.channel

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
    ) {
        // Video Player Viewport
        Box(
            modifier = if (isFullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            }
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            // Top HUD bar over video
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = {
                            if (isFullscreen) isFullscreen = false else onBack()
                        },
                        modifier = Modifier.testTag("player_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "بازگشت",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel?.name ?: "در حال پخش",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (videoResolution.isNotBlank()) {
                            Text(
                                text = "$videoResolution • ${if (playback.audioMode == AudioDubMode.LIVE_DUB) "دوبله ${playback.dubLanguage.labelFa}" else "صدای اصلی"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalCyan
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    LivePulseBadge(
                        text = when {
                            playback.audioMode == AudioDubMode.LIVE_DUB -> "LOCAL DUB"
                            playback.isSubtitleOnlyMode -> "SUBTITLE"
                            else -> "LIVE"
                        },
                        color = when {
                            playback.audioMode == AudioDubMode.LIVE_DUB -> BroadcastAmber
                            playback.isSubtitleOnlyMode -> SignalCyan
                            else -> LiveCrimson
                        }
                    )
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("player_favorite_btn")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "افزودن به علاقه‌مندی‌ها",
                            tint = if (isFavorite) BroadcastAmber else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Buffering / Dub Preparing Overlay
            if (isBuffering || playback.isPreparingDub) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(ObsidianVoid.copy(alpha = 0.78f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = if (playback.isPreparingDub) BroadcastAmber else SignalCyan,
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = if (playback.isPreparingDub) "آماده‌سازی دوبله زنده روی سرور…" else "در حال بافر استریم…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                }
            }

            // Stream Error Retry Overlay
            val displayError = playback.errorMessage ?: playerError
            if (displayError != null && !playback.isPreparingDub) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 20.dp)
                        .background(ObsidianVoid.copy(alpha = 0.92f), RoundedCornerShape(18.dp))
                        .padding(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = displayError,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { reloadNonce++ },
                            modifier = Modifier.testTag("player_retry_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalCyan,
                                contentColor = ObsidianVoid
                            )
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تلاش مجدد", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Live Translated Subtitle Overlay
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 52.dp)
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = playback.subtitlesEnabled && playback.latestSubtitle != null
                ) {
                    playback.latestSubtitle?.let { cue ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, BroadcastAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = cue.translatedText.ifBlank { cue.originalText },
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Bottom Player Controls Bar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier.testTag("player_play_pause_btn")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "پخش یا توقف",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = { isMuted = !isMuted },
                        modifier = Modifier.testTag("player_mute_btn")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "قطع یا وصل صدا",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = { reloadNonce++ },
                        modifier = Modifier.testTag("player_reload_live_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "بارگذاری مجدد استریم زنده",
                            tint = SignalCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onToggleSubtitles(!playback.subtitlesEnabled) },
                        modifier = Modifier.testTag("player_subtitle_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (playback.subtitlesEnabled) Icons.Filled.ClosedCaption else Icons.Filled.ClosedCaptionOff,
                            contentDescription = "زیرنویس زنده",
                            tint = if (playback.subtitlesEnabled) BroadcastAmber else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = { isFullscreen = !isFullscreen },
                        modifier = Modifier.testTag("player_fullscreen_btn")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = "تمام‌صفحه",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // Studio Dubbing & Proxy Controls Deck (visible in portrait / non-fullscreen)
        if (!isFullscreen) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val canLiveDub = channel?.dubbingEnabled == true && !channel.isManualSubtitleOnly && channel.isProxied

                if (canLiveDub) {
                    AudioModeSwitchBar(
                        selectedMode = playback.audioMode,
                        canDub = true,
                        onModeSelected = onSelectAudioMode
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SignalCyan.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, SignalCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ClosedCaption,
                                contentDescription = null,
                                tint = SignalCyan,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "حالت فقط زیرنویس زنده (بدون دوبله صوتی)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SignalCyan
                                )
                                Text(
                                    text = if (channel?.isManualSubtitleOnly == true) {
                                        "کانال‌های دستی فقط با زیرنویس زنده پخش می‌شوند. برای دوبله همزمان از تب «دوبله زنده» استفاده کنید."
                                    } else {
                                        "دوبله همزمان برای این کانال در پنل مدیریت فعال نشده است؛ زیرنویس زنده در دسترس است."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Status & Telemetry Strip
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (playback.audioMode == AudioDubMode.LIVE_DUB) {
                            BroadcastAmber.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (canLiveDub) Icons.Default.GraphicEq else Icons.Default.ClosedCaption,
                            contentDescription = null,
                            tint = if (playback.audioMode == AudioDubMode.LIVE_DUB) BroadcastAmber else SignalCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playback.dubStatusMessage.ifBlank { "آماده پخش استریم" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    canLiveDub -> "موتور ۱۰۰٪ لوکال روی سرور (Faster-Whisper + Argos + Piper) بدون نیاز به کلید API"
                                    channel?.isManualSubtitleOnly == true -> "پخش مستقیم کانال دستی به همراه دریافت زیرنویس زنده از موتور لوکال سرور"
                                    else -> "ویدیو بدون فشار روی سرور (-c:v copy) از طریق پراکسی شما ارسال می‌شود"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Live Dubbing OR Subtitle-Only Configuration Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = if (canLiveDub) "تنظیمات دوبله همزمان و صداهای لوکال" else "تنظیمات زیرنویس زنده",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        DubLanguageSelectorRow(
                            selectedLanguage = playback.dubLanguage,
                            onLanguageSelected = onSelectDubLanguage
                        )

                        if (canLiveDub) {
                            // Local Piper Voice Selector
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.RecordVoiceOver,
                                        contentDescription = null,
                                        tint = BroadcastAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "انتخاب صدای لوکال سرور (Piper TTS)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(LocalVoiceOption.entries, key = { it.id }) { voice ->
                                        val selected = playback.voiceId == voice.id
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectLocalVoice(voice.id) },
                                            modifier = Modifier.testTag("player_voice_${voice.id}"),
                                            label = { Text(voice.labelFa, style = MaterialTheme.typography.labelMedium) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = BroadcastAmber.copy(alpha = 0.22f),
                                                selectedLabelColor = BroadcastAmber
                                            ),
                                            border = FilterChipDefaults.filterChipBorder(
                                                enabled = true,
                                                selected = selected,
                                                selectedBorderColor = BroadcastAmber,
                                                borderColor = MaterialTheme.colorScheme.outline
                                            )
                                        )
                                    }
                                }
                            }

                            // Voice Gender Fallback Selector
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "جنسیت گوینده پشتیبان",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("male" to "صدای مرد", "female" to "صدای زن").forEach { (key, label) ->
                                        val selected = playback.voiceGender == key
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onVoiceGenderChange(key) },
                                            modifier = Modifier.testTag("voice_gender_$key"),
                                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = SignalCyan.copy(alpha = 0.2f),
                                                selectedLabelColor = SignalCyan
                                            )
                                        )
                                    }
                                }
                            }

                            // Original Background Ambience Volume Ducking
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "میزان صدای پس‌زمینه اصلی هنگام دوبله",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${(playback.originalVolumeDucking * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = BroadcastAmber
                                    )
                                }
                                Slider(
                                    value = playback.originalVolumeDucking,
                                    onValueChange = onDuckingChange,
                                    onValueChangeFinished = onApplyMix,
                                    valueRange = 0f..0.45f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = BroadcastAmber,
                                        activeTrackColor = BroadcastAmber
                                    )
                                )
                            }
                        }

                        // Live Subtitles Switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "نمایش زیرنویس زنده روی تصویر",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (canLiveDub) {
                                        "متن ترجمه‌شده هم‌زمان با صدای دوبله نمایش داده می‌شود"
                                    } else {
                                        "متن ترجمه‌شده به‌صورت زنده روی تصویر کانال نمایش داده می‌شود"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = playback.subtitlesEnabled,
                                onCheckedChange = onToggleSubtitles,
                                modifier = Modifier.testTag("player_subtitles_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = if (canLiveDub) BroadcastAmber else SignalCyan
                                )
                            )
                        }
                    }
                }

                // Live Transcript History Card (when dubbing is active)
                if (playback.recentSubtitles.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, SignalGreen.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "ترجمه زنده گفتارها",
                                style = MaterialTheme.typography.titleMedium,
                                color = SignalGreen
                            )
                            playback.recentSubtitles.reversed().forEach { cue ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            MaterialTheme.colorScheme.surfaceContainerHigh,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = cue.translatedText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (cue.originalText.isNotBlank() && cue.originalText != cue.translatedText) {
                                        Text(
                                            text = cue.originalText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
