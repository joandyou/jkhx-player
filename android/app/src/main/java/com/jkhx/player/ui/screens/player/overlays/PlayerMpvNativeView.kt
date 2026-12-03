package com.jkhx.player.ui.screens.player.overlays

import android.view.ViewGroup
import android.widget.FrameLayout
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
import androidx.media3.ui.PlayerView
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.player.AudioTrackOption
import com.jkhx.player.core.player.ExoPlayerManager
import com.jkhx.player.core.player.JkhxMpvSurfaceView
import com.jkhx.player.core.player.MpvHwdecMode
import com.jkhx.player.settings.SettingsManager
import kotlinx.coroutines.delay

/**
 * AndroidView bao bọc JkhxMpvSurfaceView (libmpv) cho trình phát phần mềm nội bộ.
 */
@Composable
fun PlayerMpvNativeView(
    hwdecMode: MpvHwdecMode,
    resizeMode: Int,
    onMpvViewReady: (JkhxMpvSurfaceView?) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    var createdView by remember { mutableStateOf<JkhxMpvSurfaceView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            createdView?.safeDestroy()
            createdView = null
            onMpvViewReady(null)
        }
    }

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
        modifier = modifier
    )
}

fun buildProxyUrlForMpv(settingsManager: SettingsManager): String? {
    if (!settingsManager.isCustomProxyEnabled.value) return null
    val host = settingsManager.customProxyHost.value.trim()
    val port = settingsManager.customProxyPort.value
    if (host.isBlank() || port <= 0) return null
    val type = settingsManager.customProxyType.value.name.lowercase()
    return if (type.contains("socks")) {
        "socks5://$host:$port"
    } else {
        "http://$host:$port"
    }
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
    onProgressUpdate: (posMs: Long, durMs: Long, playing: Boolean, buffering: Boolean) -> Unit
) {
    LaunchedEffect(activeEngine, mpvView, resolvedStream?.url) {
        if (activeEngine != "mpv" || mpvView == null || resolvedStream == null) return@LaunchedEffect
        mpvView.loadMedia(
            url = resolvedStream.url,
            headers = resolvedStream.headers ?: emptyMap(),
            startPositionMs = pendingStartMs,
            proxyUrl = buildProxyUrlForMpv(settingsManager)
        )
        mpvView.setPlaybackSpeed(currentSpeed)
    }

    LaunchedEffect(activeEngine, mpvView) {
        if (activeEngine != "mpv" || mpvView == null) return@LaunchedEffect
        while (true) {
            val pos = if (!isDraggingOrSeeking()) mpvView.currentPositionMs() else -1L
            val dur = mpvView.durationMs()
            val playing = mpvView.isPlayingNow()
            val buffering = mpvView.isBufferingNow()
            onProgressUpdate(pos, dur, playing, buffering)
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
    isDraggingOrSeeking: () -> Boolean,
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
        onProgressUpdate = onMpvProgressUpdate
    )
    if (activeEngine == "mpv") {
        val mpvHwdec by settingsManager.mpvHwdecMode.collectAsState()
        PlayerMpvNativeView(
            hwdecMode = MpvHwdecMode.fromKey(mpvHwdec),
            resizeMode = resizeMode,
            onMpvViewReady = { v ->
                onMpvViewReady(v)
                exoPlayerManager.activeMpvDelegate = v
            }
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
            onActivePlayerViewChange = onActivePlayerViewChange
        )
    }
}


