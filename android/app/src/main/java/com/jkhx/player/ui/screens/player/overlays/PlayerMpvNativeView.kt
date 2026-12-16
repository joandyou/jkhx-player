package com.jkhx.player.ui.screens.player.overlays

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.player.AudioTrackOption
import com.jkhx.player.core.player.ExoPlayerManager
import com.jkhx.player.core.player.JkhxMpvSurfaceView
import com.jkhx.player.core.player.MpvHwdecMode
import com.jkhx.player.core.player.SubtitleTrackOption
import com.jkhx.player.settings.SettingsManager
import com.jkhx.player.ui.screens.player.applySubtitleAppearance
import kotlinx.coroutines.delay

/**
 * AndroidView bao bọc JkhxMpvSurfaceView (libmpv) + SubtitleView overlay cho trình phát MPV nội bộ.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerMpvNativeView(
    hwdecMode: MpvHwdecMode,
    resizeMode: Int,
    subtitleTextSize: Float,
    subtitleIsBold: Boolean,
    subtitleTextColor: Int,
    subtitleTextOpacity: Int,
    subtitleIsOutline: Boolean,
    subtitleOutlineColor: Int,
    subtitleBottomMargin: Int,
    isLandscape: Boolean,
    onMpvViewReady: (JkhxMpvSurfaceView?) -> Unit,
    onActiveSubtitleViewChange: (SubtitleView?) -> Unit,
    onDisposeSubtitleView: (SubtitleView) -> Unit = {},
    modifier: Modifier = Modifier.fillMaxSize()
) {
    var createdView by remember { mutableStateOf<JkhxMpvSurfaceView?>(null) }
    var createdSubtitleView by remember { mutableStateOf<SubtitleView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            createdSubtitleView?.let { onDisposeSubtitleView(it) }
            createdSubtitleView = null
            createdView?.safeDestroy()
            createdView = null
            onMpvViewReady(null)
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                JkhxMpvSurfaceView(ctx).apply {
                    keepScreenOn = true
                    setHwdecMode(hwdecMode)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    createdView = this
                    onMpvViewReady(this)
                }
            },
            update = { view ->
                view.setHwdecMode(hwdecMode)
                view.setAspectRatioMode(resizeMode)
            },
            modifier = Modifier.fillMaxSize()
        )

        AndroidView(
            factory = { ctx ->
                SubtitleView(ctx).apply {
                    createdSubtitleView = this
                    onActiveSubtitleViewChange(this)
                    applySubtitleAppearance(
                        this,
                        subtitleTextSize,
                        subtitleIsBold,
                        subtitleTextColor,
                        subtitleTextOpacity,
                        subtitleIsOutline,
                        subtitleOutlineColor,
                        subtitleBottomMargin,
                        isLandscape
                    )
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    bringToFront()
                }
            },
            update = { sv ->
                sv.bringToFront()
                applySubtitleAppearance(
                    sv,
                    subtitleTextSize,
                    subtitleIsBold,
                    subtitleTextColor,
                    subtitleTextOpacity,
                    subtitleIsOutline,
                    subtitleOutlineColor,
                    subtitleBottomMargin,
                    isLandscape
                )
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

fun buildProxyUrlForMpv(settingsManager: SettingsManager): String? {
    if (!settingsManager.isCustomProxyEnabled.value) return null
    val host = settingsManager.sanitizeProxyHost(settingsManager.customProxyHost.value)
    val port = settingsManager.customProxyPort.value
    if (host.isBlank() || port <= 0) return null
    val scheme = if (settingsManager.customProxyType.value.name.lowercase().contains("socks")) "socks5" else "http"
    val user = settingsManager.customProxyUsername.value.trim()
    val pass = settingsManager.customProxyPassword.value
    val auth = if (user.isNotBlank()) {
        val encUser = java.net.URLEncoder.encode(user, "UTF-8").replace("+", "%20")
        val encPass = java.net.URLEncoder.encode(pass, "UTF-8").replace("+", "%20")
        "$encUser:$encPass@"
    } else ""
    return "$scheme://$auth$host:$port"
}

@Composable
fun MpvStreamSyncEffect(
    activeEngine: String,
    mpvView: JkhxMpvSurfaceView?,
    resolvedStream: EpisodeStream?,
    pendingStartMs: Long,
    currentSpeed: Float,
    settingsManager: SettingsManager,
    isDraggingOrSeeking: () -> Boolean,
    reloadToken: Int = 0,
    onMpvLoadError: (String) -> Unit = {},
    onProgressUpdate: (posMs: Long, durMs: Long, playing: Boolean, buffering: Boolean) -> Unit,
    onMpvTracksChanged: (List<SubtitleTrackOption>, List<AudioTrackOption>) -> Unit = { _, _ -> }
) {
    LaunchedEffect(activeEngine, mpvView, resolvedStream?.url, reloadToken) {
        if (activeEngine != "mpv" || mpvView == null || resolvedStream == null) return@LaunchedEffect
        mpvView.loadMedia(
            url = resolvedStream.url,
            headers = resolvedStream.headers ?: emptyMap(),
            startPositionMs = pendingStartMs,
            proxyUrl = buildProxyUrlForMpv(settingsManager),
            forceReload = (reloadToken > 0)
        )
        mpvView.setPlaybackSpeed(currentSpeed)
    }

    LaunchedEffect(activeEngine, mpvView, resolvedStream?.url, reloadToken) {
        if (activeEngine != "mpv" || mpvView == null) return@LaunchedEffect
        var lastTrackSignature = ""
        val loadStartTime = System.currentTimeMillis()
        var hasReportedError = false
        var consecutiveIdleCount = 0
        var p2pRetryAttempts = 0
        while (true) {
            mpvView.consumePendingSeekIfReady()
            val pos = if (!isDraggingOrSeeking()) mpvView.currentPositionMs() else -1L
            val dur = mpvView.durationMs()
            val playing = mpvView.isPlayingNow()
            val buffering = mpvView.isBufferingNow()
            onProgressUpdate(pos, dur, playing, buffering)

            if (dur > 0L || pos > 0L) {
                consecutiveIdleCount = 0
                p2pRetryAttempts = 0
            } else if (!hasReportedError && resolvedStream != null) {
                val elapsed = System.currentTimeMillis() - loadStartTime
                val isTorrent = com.jkhx.player.ui.screens.player.isTorrentP2pStream(resolvedStream)
                if (elapsed > 2_500L && mpvView.hasLoadFailedNow()) {
                    consecutiveIdleCount++
                } else {
                    consecutiveIdleCount = 0
                }
                val timeoutMs = if (isTorrent) 300_000L else 12_000L
                if (isTorrent && consecutiveIdleCount >= 4 && p2pRetryAttempts < 30 && elapsed < timeoutMs) {
                    p2pRetryAttempts++
                    consecutiveIdleCount = 0
                    val backoffMs = com.jkhx.player.ui.screens.player.computeP2pRetryDelayMs(p2pRetryAttempts, isTorrent = true)
                    delay(backoffMs)
                    mpvView.loadMedia(
                        url = resolvedStream.url,
                        headers = resolvedStream.headers ?: emptyMap(),
                        startPositionMs = pendingStartMs,
                        proxyUrl = buildProxyUrlForMpv(settingsManager),
                        forceReload = true
                    )
                    mpvView.setPlaybackSpeed(currentSpeed)
                } else if ((!isTorrent && consecutiveIdleCount >= 4) || elapsed > timeoutMs || (isTorrent && p2pRetryAttempts >= 30)) {
                    hasReportedError = true
                    onMpvLoadError("MPV không thể kết nối luồng phát")
                }
            }

            if (dur > 0L) {
                val subs = mapMpvSubtitleTracks(mpvView)
                val audios = mapMpvAudioTracks(mpvView)
                val sig = subs.joinToString(",") { "${it.id}:${it.isSelected}" } + "|" +
                    audios.joinToString(",") { "${it.id}:${it.isSelected}" }
                if (sig != lastTrackSignature) {
                    lastTrackSignature = sig
                    onMpvTracksChanged(subs, audios)
                }
            }
            delay(350)
        }
    }
}

fun mapMpvAudioTracks(mpv: JkhxMpvSurfaceView?): List<AudioTrackOption> {
    if (mpv == null) return emptyList()
    return mpv.getTracks("audio").map { t ->
        AudioTrackOption(
            id = "mpv_audio_${t.id}",
            label = t.name,
            language = t.language,
            channelCount = 0,
            sampleRate = 0,
            bitrate = 0,
            mimeType = t.codec,
            roleFlags = 0,
            isSelected = t.isSelected,
            groupIndex = t.id,
            trackIndex = 0
        )
    }
}

fun mapMpvSubtitleTracks(mpv: JkhxMpvSurfaceView?): List<SubtitleTrackOption> {
    if (mpv == null) return emptyList()
    return mpv.getTracks("sub").map { t ->
        SubtitleTrackOption(
            id = "mpv_sub_${t.id}",
            label = t.name,
            language = t.language,
            isSelected = t.isSelected,
            groupIndex = t.id,
            trackIndex = 0
        )
    }
}

@Composable
fun PlayerVideoSurfaceHost(
    activeEngine: String,
    exoPlayerManager: ExoPlayerManager,
    mpvView: JkhxMpvSurfaceView?,
    onMpvViewReady: (JkhxMpvSurfaceView?) -> Unit,
    resolvedStream: EpisodeStream?,
    pendingStartMs: Long,
    currentSpeed: Float,
    settingsManager: SettingsManager,
    resizeMode: Int,
    subtitleTextSize: Float,
    subtitleIsBold: Boolean,
    subtitleTextColor: Int,
    subtitleTextOpacity: Int,
    subtitleIsOutline: Boolean,
    subtitleOutlineColor: Int,
    subtitleBottomMargin: Int,
    isLandscape: Boolean,
    onActivePlayerViewChange: (PlayerView) -> Unit,
    onActiveSubtitleViewChange: (SubtitleView?) -> Unit,
    onDisposeSubtitleView: (SubtitleView) -> Unit = {},
    isDraggingOrSeeking: () -> Boolean,
    reloadToken: Int = 0,
    onMpvLoadError: (String) -> Unit = {},
    onMpvTracksChanged: (List<SubtitleTrackOption>, List<AudioTrackOption>) -> Unit = { _, _ -> },
    onMpvProgressUpdate: (posMs: Long, durMs: Long, playing: Boolean, buffering: Boolean) -> Unit
) {
    MpvStreamSyncEffect(
        activeEngine = activeEngine,
        mpvView = mpvView,
        resolvedStream = resolvedStream,
        pendingStartMs = pendingStartMs,
        currentSpeed = currentSpeed,
        settingsManager = settingsManager,
        isDraggingOrSeeking = isDraggingOrSeeking,
        reloadToken = reloadToken,
        onMpvLoadError = onMpvLoadError,
        onProgressUpdate = onMpvProgressUpdate,
        onMpvTracksChanged = onMpvTracksChanged
    )
    if (activeEngine == "mpv") {
        val mpvHwdec by settingsManager.mpvHwdecMode.collectAsState()
        PlayerMpvNativeView(
            hwdecMode = MpvHwdecMode.fromKey(mpvHwdec),
            resizeMode = resizeMode,
            subtitleTextSize = subtitleTextSize,
            subtitleIsBold = subtitleIsBold,
            subtitleTextColor = subtitleTextColor,
            subtitleTextOpacity = subtitleTextOpacity,
            subtitleIsOutline = subtitleIsOutline,
            subtitleOutlineColor = subtitleOutlineColor,
            subtitleBottomMargin = subtitleBottomMargin,
            isLandscape = isLandscape,
            onMpvViewReady = { v ->
                onMpvViewReady(v)
                exoPlayerManager.activeMpvDelegate = v
            },
            onActiveSubtitleViewChange = onActiveSubtitleViewChange,
            onDisposeSubtitleView = onDisposeSubtitleView
        )
    } else {
        PlayerNativeView(
            exoPlayerManager = exoPlayerManager,
            resizeMode = resizeMode,
            subtitleTextSize = subtitleTextSize,
            subtitleIsBold = subtitleIsBold,
            subtitleTextColor = subtitleTextColor,
            subtitleTextOpacity = subtitleTextOpacity,
            subtitleIsOutline = subtitleIsOutline,
            subtitleOutlineColor = subtitleOutlineColor,
            subtitleBottomMargin = subtitleBottomMargin,
            isLandscape = isLandscape,
            onActivePlayerViewChange = onActivePlayerViewChange,
            onActiveSubtitleViewChange = onActiveSubtitleViewChange
        )
    }
}
