package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.database.entity.PlaybackProgressEntity
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.platform.PlatformOrientation
import com.jkhx.player.shared.platform.ScreenOrientationLock
import com.jkhx.player.shared.player.PlatformPlayerSurface
import com.jkhx.player.shared.player.PlayerPlaybackState
import com.jkhx.player.shared.player.PlayerTrack
import com.jkhx.player.shared.player.SharedPlayerController
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.subtitle.RemoteSubtitleItem
import com.jkhx.player.shared.subtitle.SharedSrtParser
import com.jkhx.player.shared.subtitle.SubtitleCue
import com.jkhx.player.shared.tts.PlatformTts
import com.jkhx.player.shared.ui.components.glass.jkhxPlayerGlass
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val KEY_PLAYER_ASPECT = "jkhx_player_aspect_mode"
private const val KEY_PLAYER_SUB_SCALE_X10 = "jkhx_player_sub_scale_x10"
private const val KEY_PLAYER_SUB_DELAY_X10 = "jkhx_player_sub_delay_x10"

private enum class GestureAxis { NONE, HORIZONTAL, VERTICAL_LEFT, VERTICAL_RIGHT }

@Composable
fun PlayerScreen(
    container: JkhxAppContainer,
    providerId: String,
    detail: MovieDetail,
    server: EpisodeServer,
    episode: EpisodeData,
    initialStream: SharedStreamOption,
    allStreams: List<SharedStreamOption>,
    onBack: () -> Unit,
    onSwitchEpisode: (EpisodeData) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val safeEdgePx = with(density) { 36.dp.toPx() }

    var activeStream by remember(initialStream.id) { mutableStateOf(initialStream) }
    var useWebView by remember(initialStream.id) {
        mutableStateOf(initialStream.stream.type.equals("embed", ignoreCase = true))
    }
    var controller by remember { mutableStateOf<SharedPlayerController?>(null) }
    var playbackState by remember { mutableStateOf(PlayerPlaybackState()) }
    var audioTracks by remember { mutableStateOf<List<PlayerTrack>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<PlayerTrack>>(emptyList()) }
    var playbackSpeed by remember { mutableStateOf(1.0) }
    var startPositionMs by remember { mutableStateOf<Long?>(null) }

    // Persisted player preferences (re-applied across episode/stream changes)
    var aspectMode by remember {
        mutableStateOf(SettingsStore.getString(KEY_PLAYER_ASPECT, "fit").ifBlank { "fit" })
    }
    var subScale by remember {
        mutableStateOf((SettingsStore.getInt(KEY_PLAYER_SUB_SCALE_X10, 10).coerceIn(6, 18)) / 10.0)
    }
    var subDelaySec by remember {
        mutableStateOf((SettingsStore.getInt(KEY_PLAYER_SUB_DELAY_X10, 0).coerceIn(-50, 50)) / 10.0)
    }
    var volumePercent by remember { mutableStateOf(100.0) }
    var brightness by remember { mutableStateOf(0.5) }

    var showControls by remember { mutableStateOf(true) }
    var showStreamDrawer by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showOnlineSubDialog by remember { mutableStateOf(false) }
    var isLandscapeMode by remember { mutableStateOf(true) }
    var hudLabel by remember { mutableStateOf<String?>(null) }

    // AI Subtitles & Voiceover state
    var activeCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var voiceoverEnabled by remember { mutableStateOf(false) }
    var lastSpokenCueIndex by remember { mutableStateOf(-1) }
    var searchingSubtitles by remember { mutableStateOf(false) }
    var remoteSubtitles by remember { mutableStateOf<List<RemoteSubtitleItem>>(emptyList()) }
    var translatingStatus by remember { mutableStateOf<String?>(null) }
    var subtitleError by remember { mutableStateOf<String?>(null) }

    val latestState by rememberUpdatedState(playbackState)
    val latestController by rememberUpdatedState(controller)

    val episodes = server.episodes
    val currentEpIdx = remember(episodes, episode.id) {
        episodes.indexOfFirst { it.id == episode.id }
    }
    val prevEpisode = if (currentEpIdx > 0) episodes[currentEpIdx - 1] else null
    val nextEpisode = if (currentEpIdx in 0 until episodes.lastIndex) episodes[currentEpIdx + 1] else null

    val progressId = "$providerId:${detail.slug}:${episode.id}"
    val historyId = "$providerId:${detail.slug}"

    fun saveProgressNow() {
        val pos = latestState.positionMs
        val dur = latestState.durationMs
        if (pos <= 0L) return
        scope.launch {
            runCatching {
                container.database?.playbackProgressDao()?.saveProgress(
                    PlaybackProgressEntity(
                        id = progressId,
                        providerId = providerId,
                        movieSlug = detail.slug,
                        episodeId = episode.id,
                        positionMs = pos,
                        durationMs = dur
                    )
                )
                container.database?.historyDao()?.upsert(
                    HistoryEntity(
                        id = historyId,
                        providerId = providerId,
                        movieSlug = detail.slug,
                        movieName = detail.name,
                        thumbUrl = detail.posterUrl ?: detail.thumbUrl,
                        lastEpisodeId = episode.id,
                        lastEpisodeName = episode.name,
                        positionMs = pos,
                        durationMs = dur
                    )
                )
            }
        }
    }

    LaunchedEffect(progressId) {
        val saved = runCatching {
            container.database?.playbackProgressDao()?.getProgress(progressId)?.positionMs ?: 0L
        }.getOrDefault(0L)
        startPositionMs = saved
    }

    DisposableEffect(Unit) {
        PlatformOrientation.setLock(ScreenOrientationLock.LANDSCAPE)
        PlatformTts.setSpeakingCallback { isSpeaking ->
            val targetVol = if (isSpeaking) (volumePercent * 0.30).coerceAtLeast(10.0) else volumePercent
            latestController?.setVolume(targetVol)
        }
        onDispose {
            PlatformTts.setSpeakingCallback(null)
            PlatformTts.stop()
            saveProgressNow()
            controller?.release()
            PlatformOrientation.setLock(ScreenOrientationLock.UNLOCKED)
        }
    }

    // Auto-stop TTS on pause
    LaunchedEffect(playbackState.isPlaying, voiceoverEnabled) {
        if (!playbackState.isPlaying || !voiceoverEnabled) {
            PlatformTts.stop()
        }
    }

    // Real-time AI Voiceover cue trigger
    LaunchedEffect(playbackState.positionMs, playbackState.isPlaying, voiceoverEnabled, activeCues) {
        if (!voiceoverEnabled || !playbackState.isPlaying || activeCues.isEmpty()) return@LaunchedEffect
        val pos = playbackState.positionMs
        val cue = activeCues.firstOrNull { pos in it.startMs..it.endMs }
        if (cue != null && cue.index != lastSpokenCueIndex) {
            lastSpokenCueIndex = cue.index
            val ttsLang = if (container.language.value.code == "vi") "vi-VN" else "en-US"
            PlatformTts.speak(
                text = cue.text.replace('\n', ' '),
                language = ttsLang,
                rate = container.getVoiceoverRate()
            )
        }
    }

    LaunchedEffect(playbackState.isPlaying) {
        while (playbackState.isPlaying) {
            delay(5_000L)
            saveProgressNow()
        }
    }

    LaunchedEffect(showControls, playbackState.isPlaying, showStreamDrawer) {
        if (showControls && playbackState.isPlaying && !showStreamDrawer && !useWebView) {
            delay(4_000L)
            showControls = false
        }
    }

    LaunchedEffect(hudLabel) {
        if (hudLabel != null) {
            delay(1_200L)
            hudLabel = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val resumeMs = startPositionMs
        if (resumeMs != null) {
            PlatformPlayerSurface(
                url = activeStream.stream.url,
                headers = activeStream.stream.headers,
                subtitles = activeStream.stream.subtitles,
                isEmbed = activeStream.stream.type.equals("embed", ignoreCase = true),
                useWebView = useWebView,
                startPositionMs = resumeMs,
                onControllerReady = { ctrl ->
                    controller = ctrl
                    ctrl.setSpeed(playbackSpeed)
                    ctrl.setAspectMode(aspectMode)
                    ctrl.setVolume(volumePercent)
                    ctrl.setSubtitleStyle(subScale, subDelaySec)
                    ctrl.updateNowPlaying(
                        title = detail.name,
                        subtitle = episode.name,
                        artworkUrl = detail.posterUrl ?: detail.thumbUrl
                    )
                },
                onStateChanged = { playbackState = it },
                onTracksChanged = { audio, subs ->
                    audioTracks = audio
                    subtitleTracks = subs
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Safe-area gesture & tap layer (only in native MPV mode so WebView touches pass through)
        if (!useWebView) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(useWebView, safeEdgePx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val inSafeZone = down.position.x in safeEdgePx..(w - safeEdgePx) &&
                                down.position.y in safeEdgePx..(h - safeEdgePx)
                            if (!inSafeZone) return@awaitEachGesture

                            val touchSlop = viewConfiguration.touchSlop
                            var axis = GestureAxis.NONE
                            var totalDx = 0f
                            var totalDy = 0f
                            val startPosMs = latestState.positionMs
                            val startDurMs = latestState.durationMs
                            val startVol = volumePercent
                            val startBright = brightness
                            var pendingSeekMs: Long? = null

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break

                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDx += dx
                                totalDy += dy

                                if (axis == GestureAxis.NONE) {
                                    if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                        axis = if (abs(totalDx) >= abs(totalDy)) {
                                            GestureAxis.HORIZONTAL
                                        } else if (down.position.x < w / 2f) {
                                            GestureAxis.VERTICAL_LEFT
                                        } else {
                                            GestureAxis.VERTICAL_RIGHT
                                        }
                                    }
                                }

                                when (axis) {
                                    GestureAxis.HORIZONTAL -> {
                                        if (startDurMs > 0L) {
                                            val deltaMs = ((totalDx / w) * 90_000f).toLong()
                                            val target = (startPosMs + deltaMs).coerceIn(0L, startDurMs)
                                            pendingSeekMs = target
                                            val deltaSec = (deltaMs / 1000L)
                                            val sign = if (deltaSec >= 0) "+" else ""
                                            hudLabel = "${formatDurationMs(target)} ($sign${deltaSec}s)"
                                        }
                                    }
                                    GestureAxis.VERTICAL_LEFT -> {
                                        val nextBright = (startBright - (totalDy / h) * 1.2).coerceIn(0.05, 1.0)
                                        brightness = nextBright
                                        latestController?.setScreenBrightness(nextBright)
                                        hudLabel = "${strings.playerBrightness}: ${(nextBright * 100).roundToInt()}%"
                                    }
                                    GestureAxis.VERTICAL_RIGHT -> {
                                        val nextVol = (startVol - (totalDy / h) * 160.0).coerceIn(0.0, 200.0)
                                        volumePercent = nextVol
                                        latestController?.setVolume(nextVol)
                                        hudLabel = "${strings.playerVolume}: ${nextVol.roundToInt()}%"
                                    }
                                    GestureAxis.NONE -> Unit
                                }
                            }

                            if (axis == GestureAxis.NONE) {
                                showControls = !showControls
                            } else if (axis == GestureAxis.HORIZONTAL) {
                                pendingSeekMs?.let { latestController?.seekTo(it) }
                            }
                        }
                    }
            )
        }

        // Gesture HUD Pill
        hudLabel?.let { label ->
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = ShapeTokens.LargeChip,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = dimens.space16, vertical = dimens.space10),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                ) {
                    val icon = when {
                        label.startsWith(strings.playerBrightness) -> Icons.Default.Brightness6
                        label.startsWith(strings.playerVolume) -> Icons.Default.VolumeUp
                        else -> Icons.Default.Forward10
                    }
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (playbackState.isBuffering && playbackState.errorMessage == null && hudLabel == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(dimens.space8)
            ) {
                CircularProgressIndicator(color = Color.White)
                Text(strings.playerBuffering, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }

        playbackState.errorMessage?.let { err ->
            Card(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(dimens.space20),
                shape = ShapeTokens.Card,
                colors = CardDefaults.cardColors(containerColor = Color(0xDD1A1A1E))
            ) {
                Column(
                    modifier = Modifier.padding(dimens.space16),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(dimens.space10)
                ) {
                    Text(strings.playerErrorFallback, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    Text(err, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(dimens.space8)) {
                        if (!useWebView) {
                            Button(onClick = { useWebView = true }) {
                                Text(strings.playerSwitchToWebView)
                            }
                        }
                        if (allStreams.size > 1) {
                            Button(onClick = { showStreamDrawer = true }) {
                                Text(strings.playerStreams)
                            }
                        }
                    }
                }
            }
        }

        if (showControls || useWebView) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .safeDrawingPadding()
                    .padding(horizontal = dimens.space12, vertical = dimens.space6),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        saveProgressNow()
                        controller?.release()
                        onBack()
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back, tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${server.serverName} • ${episode.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!activeStream.stream.type.equals("embed", ignoreCase = true)) {
                    TextButton(onClick = { useWebView = !useWebView }) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (useWebView) strings.playerSwitchToMpv else strings.playerSwitchToWebView,
                            color = Color.White
                        )
                    }
                }

                if (allStreams.size > 1) {
                    TextButton(onClick = { showStreamDrawer = true }) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.playerStreams, color = Color.White)
                    }
                }
            }
        }

        if (showControls && !useWebView) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(dimens.space20),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (prevEpisode != null) {
                    IconButton(
                        onClick = {
                            saveProgressNow()
                            controller?.release()
                            onSwitchEpisode(prevEpisode)
                        }
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = strings.playerPrevEpisode, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
                IconButton(
                    onClick = {
                        val target = (playbackState.positionMs - 10_000L).coerceAtLeast(0L)
                        controller?.seekTo(target)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Replay10, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
                IconButton(
                    onClick = {
                        if (playbackState.isPlaying) controller?.pause() else controller?.play()
                    },
                    modifier = Modifier.size(60.dp)
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(48.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val target = playbackState.positionMs + 10_000L
                        controller?.seekTo(target)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Forward10, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
                if (nextEpisode != null) {
                    IconButton(
                        onClick = {
                            saveProgressNow()
                            controller?.release()
                            onSwitchEpisode(nextEpisode)
                        }
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = strings.playerNextEpisode, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(horizontal = dimens.space12, vertical = dimens.space8)
                    .jkhxPlayerGlass(shape = ShapeTokens.Card)
                    .padding(horizontal = dimens.space12, vertical = dimens.space6)
            ) {
                val duration = playbackState.durationMs.coerceAtLeast(1L)
                val pos = playbackState.positionMs.coerceIn(0L, duration)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                ) {
                    Text(formatDurationMs(pos), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = pos.toFloat() / duration.toFloat(),
                        onValueChange = { fraction ->
                            controller?.seekTo((fraction * duration).toLong())
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Text(formatDurationMs(playbackState.durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(dimens.space4),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showSpeedDialog = true }) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${playbackSpeed}x", color = Color.White, maxLines = 1)
                    }
                    TextButton(onClick = {
                        val modes = listOf("fit", "fill", "16:9", "4:3")
                        val next = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                        aspectMode = next
                        SettingsStore.putString(KEY_PLAYER_ASPECT, next)
                        controller?.setAspectMode(next)
                    }) {
                        Icon(Icons.Default.AspectRatio, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        val label = when (aspectMode) {
                            "fill" -> strings.playerAspectFill
                            "16:9" -> "16:9"
                            "4:3" -> "4:3"
                            else -> strings.playerAspectFit
                        }
                        Text(label, color = Color.White, maxLines = 1)
                    }
                    if (audioTracks.isNotEmpty()) {
                        TextButton(onClick = { showAudioDialog = true }) {
                            Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.playerAudio, color = Color.White, maxLines = 1)
                        }
                    }
                    TextButton(onClick = { showSubDialog = true }) {
                        Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.playerSubtitles, color = Color.White, maxLines = 1)
                    }
                    TextButton(onClick = {
                        voiceoverEnabled = !voiceoverEnabled
                        if (!voiceoverEnabled) {
                            PlatformTts.stop()
                        } else {
                            lastSpokenCueIndex = -1
                        }
                    }) {
                        Icon(
                            Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = if (voiceoverEnabled) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (voiceoverEnabled) strings.playerVoiceoverOn else strings.playerVoiceoverOff,
                            color = if (voiceoverEnabled) MaterialTheme.colorScheme.primary else Color.White,
                            maxLines = 1
                        )
                    }
                    TextButton(onClick = {
                        isLandscapeMode = !isLandscapeMode
                        PlatformOrientation.setLock(
                            if (isLandscapeMode) ScreenOrientationLock.LANDSCAPE else ScreenOrientationLock.PORTRAIT
                        )
                    }) {
                        Icon(Icons.Default.ScreenRotation, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.playerRotateScreen, color = Color.White, maxLines = 1)
                    }
                }
            }
        }

        if (showStreamDrawer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { showStreamDrawer = false }
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(340.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(dimens.space12),
                        verticalArrangement = Arrangement.spacedBy(dimens.space8)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.playerStreams, style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { showStreamDrawer = false }) {
                                Icon(Icons.Default.Close, contentDescription = strings.close)
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(dimens.space8)) {
                            items(allStreams, key = { it.id }) { option ->
                                val isSelected = option.id == activeStream.id
                                Card(
                                    shape = ShapeTokens.Card,
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(ShapeTokens.Card)
                                        .clickable {
                                            saveProgressNow()
                                            activeStream = option
                                            useWebView = option.stream.type.equals("embed", ignoreCase = true)
                                            startPositionMs = playbackState.positionMs
                                            showStreamDrawer = false
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(dimens.space10),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(option.groupLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Text(option.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedDialog) {
        val speeds = listOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text(strings.playerSpeed) },
            text = {
                Column {
                    speeds.forEach { spd ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackSpeed = spd
                                    controller?.setSpeed(spd)
                                    showSpeedDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = playbackSpeed == spd, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("${spd}x")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeedDialog = false }) { Text(strings.close) } }
        )
    }

    if (showAudioDialog) {
        AlertDialog(
            onDismissRequest = { showAudioDialog = false },
            title = { Text(strings.playerAudio) },
            text = {
                Column {
                    audioTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    controller?.selectAudioTrack(track.id)
                                    showAudioDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = track.isSelected, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(track.title)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAudioDialog = false }) { Text(strings.close) } }
        )
    }

    if (showSubDialog) {
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text(strings.playerSubtitles) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (subtitleTracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    controller?.selectSubtitleTrack(0)
                                    showSubDialog = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = subtitleTracks.none { it.isSelected }, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.playerSubtitlesOff)
                        }
                        subtitleTracks.forEach { track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        controller?.selectSubtitleTrack(track.id)
                                        showSubDialog = false
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = track.isSelected, onClick = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(track.title)
                            }
                        }
                        HorizontalDivider()
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.playerSubScale, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val next = ((subScale * 10).roundToInt() - 1).coerceIn(6, 18)
                                subScale = next / 10.0
                                SettingsStore.putInt(KEY_PLAYER_SUB_SCALE_X10, next)
                                controller?.setSubtitleStyle(subScale, subDelaySec)
                            }) { Text("-") }
                            Text("${subScale}x", style = MaterialTheme.typography.labelLarge)
                            TextButton(onClick = {
                                val next = ((subScale * 10).roundToInt() + 1).coerceIn(6, 18)
                                subScale = next / 10.0
                                SettingsStore.putInt(KEY_PLAYER_SUB_SCALE_X10, next)
                                controller?.setSubtitleStyle(subScale, subDelaySec)
                            }) { Text("+") }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.playerSubDelay, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val next = ((subDelaySec * 10).roundToInt() - 5).coerceIn(-50, 50)
                                subDelaySec = next / 10.0
                                SettingsStore.putInt(KEY_PLAYER_SUB_DELAY_X10, next)
                                controller?.setSubtitleStyle(subScale, subDelaySec)
                            }) { Text("-0.5s") }
                            Text("${subDelaySec}s", style = MaterialTheme.typography.labelLarge)
                            TextButton(onClick = {
                                val next = ((subDelaySec * 10).roundToInt() + 5).coerceIn(-50, 50)
                                subDelaySec = next / 10.0
                                SettingsStore.putInt(KEY_PLAYER_SUB_DELAY_X10, next)
                                controller?.setSubtitleStyle(subScale, subDelaySec)
                            }) { Text("+0.5s") }
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                showSubDialog = false
                                showOnlineSubDialog = true
                                scope.launch {
                                    searchingSubtitles = true
                                    subtitleError = null
                                    remoteSubtitles = container.subtitleService.searchSubtitles(
                                        detail = detail,
                                        episode = episode,
                                        openSubtitlesApiKey = container.getOpenSubtitlesApiKey(),
                                        subdlApiKey = container.getSubdlApiKey()
                                    )
                                    searchingSubtitles = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(strings.playerSearchSubtitles, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (activeCues.isNotEmpty() && container.getGeminiApiKey().isNotBlank()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    subtitleError = null
                                    runCatching {
                                        val translated = container.subtitleService.translateCuesWithGemini(
                                            cues = activeCues,
                                            targetLanguageName = if (container.language.value.code == "vi") "Vietnamese" else "English",
                                            apiKey = container.getGeminiApiKey(),
                                            model = container.getGeminiModel()
                                        ) { done, total ->
                                            translatingStatus = "${strings.playerTranslatingProgress}: $done/$total"
                                        }
                                        val srt = SharedSrtParser.formatSrt(translated)
                                        val path = container.subtitleService.saveSubtitleToCache(
                                            "gemini_${detail.slug}_${episode.id}.srt",
                                            srt
                                        )
                                        activeCues = translated
                                        lastSpokenCueIndex = -1
                                        controller?.addExternalSubtitle(path, "Gemini AI")
                                    }.onFailure { err ->
                                        subtitleError = err.message
                                    }
                                    translatingStatus = null
                                }
                            },
                            enabled = translatingStatus == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(translatingStatus ?: strings.playerTranslateGemini)
                        }
                    }

                    subtitleError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubDialog = false }) { Text(strings.close) } }
        )
    }

    if (showOnlineSubDialog) {
        AlertDialog(
            onDismissRequest = { showOnlineSubDialog = false },
            title = { Text(strings.playerSearchSubtitles) },
            text = {
                when {
                    searchingSubtitles -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(strings.loading)
                        }
                    }
                    remoteSubtitles.isEmpty() -> {
                        Text(strings.playerNoSubtitlesFound)
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.6f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(remoteSubtitles, key = { it.id }) { item ->
                                Surface(
                                    shape = ShapeTokens.SmallPill,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(ShapeTokens.SmallPill)
                                        .clickable {
                                            showOnlineSubDialog = false
                                            scope.launch {
                                                runCatching {
                                                    val raw = container.subtitleService.downloadSubtitleText(
                                                        item = item,
                                                        openSubtitlesApiKey = container.getOpenSubtitlesApiKey()
                                                    )
                                                    val cues = SharedSrtParser.parse(raw)
                                                    val srt = if (cues.isNotEmpty()) SharedSrtParser.formatSrt(cues) else raw
                                                    val path = container.subtitleService.saveSubtitleToCache(
                                                        "sub_${item.id}.srt",
                                                        srt
                                                    )
                                                    activeCues = cues
                                                    lastSpokenCueIndex = -1
                                                    controller?.addExternalSubtitle(path, "${item.providerName} (${item.language})")
                                                }.onFailure { err ->
                                                    subtitleError = err.message
                                                }
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "${item.providerName} • ${item.language.uppercase()}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOnlineSubDialog = false }) { Text(strings.close) } }
        )
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    fun pad(v: Long) = if (v < 10) "0$v" else "$v"
    return if (h > 0) "${pad(h)}:${pad(m)}:${pad(s)}" else "${pad(m)}:${pad(s)}"
}
