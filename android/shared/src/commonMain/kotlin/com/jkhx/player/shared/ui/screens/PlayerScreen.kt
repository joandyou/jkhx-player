package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.database.entity.PlaybackProgressEntity
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.stremio.StremioTorrentStats
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.platform.PlatformOrientation
import com.jkhx.player.shared.platform.ScreenOrientationLock
import com.jkhx.player.shared.player.PlatformPlayerSurface
import com.jkhx.player.shared.player.PlayerPlaybackState
import com.jkhx.player.shared.player.PlayerTrack
import com.jkhx.player.shared.player.SharedPlayerController
import com.jkhx.player.shared.player.SharedSubtitleStyle
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.subtitle.RemoteSubtitleItem
import com.jkhx.player.shared.subtitle.SharedSrtParser
import com.jkhx.player.shared.subtitle.SubtitleCue
import com.jkhx.player.shared.tts.PlatformTts
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.PlayerSubtitlePanel
import com.jkhx.player.shared.ui.components.glass.jkhxPlayerGlass
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val KEY_PLAYER_ASPECT = "jkhx_player_aspect_mode"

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
    var subtitleStyle by remember { mutableStateOf(container.getSubtitleStyle()) }
    var volumePercent by remember { mutableStateOf(100.0) }
    var brightness by remember { mutableStateOf(0.5) }

    var showControls by remember { mutableStateOf(false) }
    var hasPlaybackStarted by remember(activeStream.id) { mutableStateOf(false) }
    var retryToken by remember(activeStream.id) { mutableStateOf(0) }
    var showStreamDrawer by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showResumeDialog by remember(providerId, detail.slug, episode.id) { mutableStateOf(false) }
    var resumeTargetMs by remember(providerId, detail.slug, episode.id) { mutableStateOf(0L) }
    var isLandscapeMode by remember { mutableStateOf(true) }
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var torrentStats by remember { mutableStateOf<StremioTorrentStats?>(null) }
    var p2pAutoRetryCount by remember(activeStream.id) { mutableStateOf(0) }
    var lastP2pDownloaded by remember(activeStream.id) { mutableStateOf(0L) }

    // AI Subtitles & Voiceover state
    var activeCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var voiceoverEnabled by remember { mutableStateOf(false) }
    var voiceoverVoiceId by remember { mutableStateOf(container.getTtsVoiceId()) }
    var voiceoverDuckingPercent by remember { mutableStateOf(container.getVoiceoverDuckingPercent()) }
    var voiceoverRate by remember { mutableStateOf(container.getVoiceoverRate()) }
    var lastSpokenCueIndex by remember { mutableStateOf(-1) }
    var lastSpokenText by remember { mutableStateOf("") }
    var ttsJob by remember { mutableStateOf<Job?>(null) }
    var duckRestoreJob by remember { mutableStateOf<Job?>(null) }
    val ttsAudioCache = remember(activeStream.id, voiceoverVoiceId, voiceoverRate) { mutableMapOf<Int, ByteArray>() }
    val ttsPrefetchJobs = remember(activeStream.id, voiceoverVoiceId, voiceoverRate) { mutableMapOf<Int, Job>() }
    var subSearchQuery by remember(detail.slug) {
        mutableStateOf(detail.originName?.takeIf { it.isNotBlank() } ?: detail.name)
    }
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
        if (showResumeDialog) return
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
        val savedFromProgress = runCatching {
            container.database?.playbackProgressDao()?.getProgress(progressId)?.positionMs ?: 0L
        }.getOrDefault(0L)
        val saved = if (savedFromProgress > 0L) {
            savedFromProgress
        } else {
            runCatching {
                container.database?.historyDao()?.getAllHistorySync()
                    ?.firstOrNull { it.id == historyId && it.lastEpisodeId == episode.id }
                    ?.positionMs ?: 0L
            }.getOrDefault(0L)
        }
        if (saved > 5_000L) {
            resumeTargetMs = saved
            showResumeDialog = true
        }
        startPositionMs = saved
    }

    var resolvedLogoUrl by remember(detail.slug, detail.logoUrl) {
        mutableStateOf(detail.logoUrl?.trim()?.takeIf { it.isNotBlank() })
    }
    LaunchedEffect(detail.slug, detail.logoUrl) {
        if (resolvedLogoUrl.isNullOrBlank() && com.jkhx.player.core.network.tmdb.TmdbConfig.hasApiKey()) {
            val fetched = runCatching {
                container.tmdbRepository.resolveLogoUrl(
                    tmdbId = detail.tmdbId,
                    title = detail.name,
                    originName = detail.originName,
                    type = detail.type
                )
            }.getOrNull()
            if (!fetched.isNullOrBlank()) {
                resolvedLogoUrl = fetched
            }
        }
    }

    LaunchedEffect(playbackState.isPlaying, playbackState.isBuffering, playbackState.positionMs, playbackState.errorMessage) {
        if (playbackState.errorMessage == null && !playbackState.isBuffering && (playbackState.isPlaying || playbackState.positionMs > 0L)) {
            hasPlaybackStarted = true
        }
    }

    LaunchedEffect(playbackState.isBuffering, hasPlaybackStarted) {
        if (hasPlaybackStarted && playbackState.isBuffering) {
            showControls = false
        }
    }

    LaunchedEffect(
        showControls,
        playbackState.isPlaying,
        playbackState.isBuffering,
        hasPlaybackStarted,
        showStreamDrawer,
        showSpeedDialog,
        showAudioDialog,
        showSubDialog
    ) {
        if (showControls && playbackState.isPlaying && hasPlaybackStarted && !playbackState.isBuffering &&
            !showStreamDrawer && !showSpeedDialog && !showAudioDialog && !showSubDialog
        ) {
            delay(4_000L)
            showControls = false
        }
    }

    DisposableEffect(Unit) {
        PlatformOrientation.setLock(ScreenOrientationLock.LANDSCAPE)
        PlatformTts.setSpeakingCallback { isSpeaking ->
            if (isSpeaking) {
                duckRestoreJob?.cancel()
                duckRestoreJob = null
                val duckVol = (volumePercent * (voiceoverDuckingPercent / 100.0)).coerceAtLeast(10.0)
                latestController?.setVolume(duckVol)
            } else {
                duckRestoreJob?.cancel()
                duckRestoreJob = scope.launch {
                    delay(450L)
                    latestController?.setVolume(volumePercent)
                }
            }
        }
        onDispose {
            ttsJob?.cancel()
            ttsJob = null
            duckRestoreJob?.cancel()
            duckRestoreJob = null
            ttsPrefetchJobs.values.forEach { it.cancel() }
            ttsPrefetchJobs.clear()
            ttsAudioCache.clear()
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
            ttsJob?.cancel()
            ttsJob = null
            lastSpokenText = ""
            PlatformTts.stop()
            if (!voiceoverEnabled) {
                ttsPrefetchJobs.values.forEach { it.cancel() }
                ttsPrefetchJobs.clear()
                duckRestoreJob?.cancel()
                duckRestoreJob = null
                controller?.setVolume(volumePercent)
            }
        }
    }

    // Prefetch upcoming 3 subtitle cues via TTS gateway so playback has zero HTTP latency
    LaunchedEffect(playbackState.positionMs, voiceoverEnabled, activeCues, voiceoverVoiceId, voiceoverRate) {
        if (!voiceoverEnabled || activeCues.isEmpty()) return@LaunchedEffect
        val gatewayEndpoint = container.getTtsGatewayEndpoint()
        if (gatewayEndpoint.isBlank()) return@LaunchedEffect

        val pos = playbackState.positionMs
        val nextIdx = activeCues.indexOfFirst { it.endMs >= pos }
        if (nextIdx < 0) return@LaunchedEffect

        val minKeepIdx = activeCues[nextIdx].index - 3
        val staleKeys = ttsAudioCache.keys.filter { it < minKeepIdx }
        staleKeys.forEach { ttsAudioCache.remove(it) }
        if (ttsAudioCache.size > 20) {
            ttsAudioCache.keys.sorted().take(ttsAudioCache.size - 20).forEach { ttsAudioCache.remove(it) }
        }

        val endIdx = minOf(nextIdx + 2, activeCues.lastIndex)
        for (i in nextIdx..endIdx) {
            val cue = activeCues[i]
            val cueIdx = cue.index
            val cueText = cue.text.replace('\n', ' ').trim()
            if (cueText.isBlank() || ttsAudioCache.containsKey(cueIdx) || ttsPrefetchJobs[cueIdx]?.isActive == true) {
                continue
            }
            ttsPrefetchJobs[cueIdx] = scope.launch {
                val bytes = container.ttsGatewayClient.synthesize(
                    endpoint = gatewayEndpoint,
                    apiKey = container.getTtsGatewayApiKey(),
                    text = cueText,
                    voiceId = voiceoverVoiceId,
                    speechRate = voiceoverRate
                )
                if (bytes != null && bytes.isNotEmpty()) {
                    ttsAudioCache[cueIdx] = bytes
                }
                ttsPrefetchJobs.remove(cueIdx)
            }
        }
    }

    // Real-time AI Voiceover cue trigger (supports parsed cues + live MPV sub-text; runs in scope.launch so position ticks don't cancel HTTP synthesis)
    LaunchedEffect(
        playbackState.positionMs,
        playbackState.currentSubtitleText,
        playbackState.isPlaying,
        voiceoverEnabled,
        activeCues
    ) {
        if (!voiceoverEnabled || !playbackState.isPlaying) return@LaunchedEffect

        var matchedCueIndex: Int? = null
        val nextText: String? = if (activeCues.isNotEmpty()) {
            val pos = playbackState.positionMs
            val cue = activeCues.firstOrNull { pos in it.startMs..it.endMs }
            if (cue != null && cue.index != lastSpokenCueIndex) {
                lastSpokenCueIndex = cue.index
                matchedCueIndex = cue.index
                cue.text.replace('\n', ' ').trim()
            } else {
                null
            }
        } else {
            playbackState.currentSubtitleText
                ?.replace('\n', ' ')
                ?.trim()
                ?.takeIf { it.isNotBlank() && it != lastSpokenText }
        }

        if (!nextText.isNullOrBlank() && nextText != lastSpokenText) {
            lastSpokenText = nextText
            val cachedBytes = matchedCueIndex?.let { ttsAudioCache[it] }
            if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                ttsJob?.cancel()
                ttsJob = null
                PlatformTts.playAudioBytes(cachedBytes)
            } else {
                ttsJob?.cancel()
                ttsJob = scope.launch {
                    val gatewayEndpoint = container.getTtsGatewayEndpoint()
                    if (gatewayEndpoint.isNotBlank()) {
                        val bytes = container.ttsGatewayClient.synthesize(
                            endpoint = gatewayEndpoint,
                            apiKey = container.getTtsGatewayApiKey(),
                            text = nextText,
                            voiceId = voiceoverVoiceId,
                            speechRate = voiceoverRate
                        )
                        if (bytes != null && bytes.isNotEmpty()) {
                            matchedCueIndex?.let { ttsAudioCache[it] = bytes }
                            PlatformTts.playAudioBytes(bytes)
                        }
                        return@launch
                    }
                    PlatformTts.speak(
                        text = nextText,
                        language = container.getVoiceoverLanguage(),
                        rate = voiceoverRate
                    )
                }
            }
        }
    }

    LaunchedEffect(playbackState.isPlaying, hasPlaybackStarted) {
        if (!playbackState.isPlaying && hasPlaybackStarted) {
            saveProgressNow()
        }
        while (playbackState.isPlaying) {
            delay(2_000L)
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

    LaunchedEffect(activeStream.id, activeStream.stream.torrentInfoHash) {
        torrentStats = null
        if (!container.isTorrentStreamingEnabled()) return@LaunchedEffect
        val infoHash = activeStream.stream.torrentInfoHash?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val stremioClient = container.pluginManager.getStremioClient()
        while (true) {
            val mode = container.getStreamingEngineMode()
            val stats = if (mode == "stremio") {
                val url = container.getStremioServerUrl()
                if (url.isNotBlank()) stremioClient.fetchTorrentStats(url, infoHash) else null
            } else {
                val url = container.getTorrServerUrl()
                if (url.isNotBlank()) {
                    stremioClient.fetchTorrServerStats(url, container.getTorrServerAuthHeader(), infoHash)
                } else null
            }
            if (stats != null) {
                torrentStats = stats
                if (stats.downloaded > lastP2pDownloaded) {
                    lastP2pDownloaded = stats.downloaded
                    if (p2pAutoRetryCount > 0) p2pAutoRetryCount = (p2pAutoRetryCount - 2).coerceAtLeast(0)
                }
            }
            delay(1_500L)
        }
    }

    LaunchedEffect(playbackState.isPlaying, playbackState.positionMs) {
        if (playbackState.isPlaying || playbackState.positionMs > 0L) {
            p2pAutoRetryCount = 0
        }
    }

    LaunchedEffect(playbackState.errorMessage, activeStream.id, useWebView) {
        val stream = activeStream.stream
        val isTorrentStream = !stream.torrentInfoHash.isNullOrBlank() ||
            !stream.stremioServerUrl.isNullOrBlank() ||
            stream.type.equals("torrent", ignoreCase = true) ||
            stream.url.contains(":11470") ||
            stream.url.contains("/stream?link=", ignoreCase = true)
        if (!useWebView && isTorrentStream && playbackState.errorMessage != null && p2pAutoRetryCount < 60) {
            p2pAutoRetryCount++
            val backoffMs = when {
                p2pAutoRetryCount <= 3 -> 4_000L
                p2pAutoRetryCount <= 8 -> 6_000L
                p2pAutoRetryCount <= 15 -> 8_000L
                else -> 10_000L
            }
            playbackState = playbackState.copy(errorMessage = null, isBuffering = true)
            delay(backoffMs)
            retryToken++
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val resumeMs = startPositionMs
        if (resumeMs != null) {
            key(retryToken) {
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
                        ctrl.setSubtitleStyle(subtitleStyle)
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

        val showBufferingOverlay = !useWebView &&
            playbackState.errorMessage == null &&
            hudLabel == null &&
            (playbackState.isBuffering || !hasPlaybackStarted) &&
            !showControls

        if (showBufferingOverlay) {
            val artwork = detail.posterUrl ?: detail.thumbUrl
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
            ) {
                if (!artwork.isNullOrBlank()) {
                    JkhxAsyncImage(
                        url = artwork,
                        contentDescription = detail.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.24f)
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = dimens.space24),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(dimens.space10)
                ) {
                    com.jkhx.player.shared.ui.components.JkhxLogoOrFallback(
                        logoUrl = resolvedLogoUrl,
                        contentDescription = detail.name,
                        alignment = Alignment.Center,
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .heightIn(max = 72.dp),
                        fallback = {
                            Text(
                                text = detail.name,
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    val serverSubtitle = "${server.serverName} • ${episode.name}"
                    Text(
                        text = serverSubtitle,
                        color = Color.White.copy(alpha = 0.82f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeStream.title.isNotBlank() && !activeStream.title.equals(serverSubtitle, ignoreCase = true)) {
                        Text(
                            text = activeStream.title,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    CircularProgressIndicator(color = Color.White)
                    Text(strings.playerBuffering, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)

                    val activeTorrent = torrentStats?.takeIf {
                        it.downloadSpeed > 0L || it.peers > 0 || it.swarmConnections > 0 || it.downloaded > 0L
                    }
                    if (activeTorrent != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "↓ ${activeTorrent.downloadSpeedFormatted}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.14f)
                            ) {
                                val peersCount = if (activeTorrent.peers > 0) activeTorrent.peers else activeTorrent.swarmConnections
                                Text(
                                    text = "Peers: $peersCount",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (activeTorrent.downloaded > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = activeTorrent.downloadedFormatted,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "↓ ${formatTransferSpeed(playbackState.cacheSpeedBytesPerSec)}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (playbackState.bufferedBytes > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = formatByteSize(playbackState.bufferedBytes),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (playbackState.bufferPercent in 1..99) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "${playbackState.bufferPercent}%",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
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
                        Button(
                            onClick = {
                                playbackState = playbackState.copy(errorMessage = null, isBuffering = true)
                                hasPlaybackStarted = false
                                retryToken++
                            }
                        ) {
                            Text(strings.retry)
                        }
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
                    val engineLabel = if (useWebView) "WebView" else "MPV"
                    val statsSummary = torrentStats?.let { stats ->
                        val peersCount = if (stats.peers > 0) stats.peers else stats.swarmConnections
                        "$engineLabel • ↓ ${stats.downloadSpeedFormatted} • Peers: $peersCount • ${stats.downloadedFormatted}"
                    } ?: buildList {
                        add(engineLabel)
                        add("↓ ${formatTransferSpeed(playbackState.cacheSpeedBytesPerSec)}")
                        if (playbackState.bufferedBytes > 0L) {
                            add(formatByteSize(playbackState.bufferedBytes))
                        }
                        if (playbackState.bufferPercent in 1..99) {
                            add("${playbackState.bufferPercent}%")
                        }
                    }.joinToString(" • ")
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = ShapeTokens.SmallPill,
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(
                            text = statsSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showSpeedDialog = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.Speed,
                            contentDescription = strings.playerSpeed,
                            tint = if (playbackSpeed != 1.0) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            val modes = listOf("fit", "fill", "16:9", "4:3")
                            val next = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                            aspectMode = next
                            SettingsStore.putString(KEY_PLAYER_ASPECT, next)
                            controller?.setAspectMode(next)
                            hudLabel = when (next) {
                                "fill" -> strings.playerAspectFill
                                "16:9" -> "16:9"
                                "4:3" -> "4:3"
                                else -> strings.playerAspectFit
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.AspectRatio,
                            contentDescription = strings.playerAspectFit,
                            tint = if (aspectMode != "fit") MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (audioTracks.isNotEmpty()) {
                        IconButton(
                            onClick = { showAudioDialog = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Default.Audiotrack,
                                contentDescription = strings.playerAudio,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            showSubDialog = true
                            if (remoteSubtitles.isEmpty() && !searchingSubtitles) {
                                scope.launch {
                                    searchingSubtitles = true
                                    subtitleError = null
                                    remoteSubtitles = container.subtitleService.searchSubtitles(
                                        detail = detail,
                                        episode = episode,
                                        openSubtitlesApiKey = container.getOpenSubtitlesApiKey(),
                                        subdlApiKey = container.getSubdlApiKey(),
                                        customQuery = subSearchQuery
                                    )
                                    searchingSubtitles = false
                                }
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.Subtitles,
                            contentDescription = strings.playerSubtitles,
                            tint = if (subtitleTracks.any { it.isSelected } || activeCues.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            voiceoverEnabled = !voiceoverEnabled
                            if (!voiceoverEnabled) {
                                PlatformTts.stop()
                            } else {
                                lastSpokenCueIndex = -1
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.RecordVoiceOver,
                            contentDescription = strings.playerVoiceoverOn,
                            tint = if (voiceoverEnabled) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            isLandscapeMode = !isLandscapeMode
                            PlatformOrientation.setLock(
                                if (isLandscapeMode) ScreenOrientationLock.LANDSCAPE else ScreenOrientationLock.PORTRAIT
                            )
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.ScreenRotation,
                            contentDescription = strings.playerRotateScreen,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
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

    if (showResumeDialog && resumeTargetMs > 5_000L) {
        AlertDialog(
            onDismissRequest = { showResumeDialog = false },
            title = { Text(strings.resumeDialogTitle) },
            text = { Text("${strings.resumeFromPosition} ${formatDurationMs(resumeTargetMs)}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResumeDialog = false
                        controller?.seekTo(resumeTargetMs)
                    }
                ) {
                    Text("${strings.resumeFromPosition} ${formatDurationMs(resumeTargetMs)}")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showResumeDialog = false
                        controller?.seekTo(0L)
                    }
                ) {
                    Text(strings.startFromBeginning)
                }
            }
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

    PlayerSubtitlePanel(
        visible = showSubDialog,
        onDismiss = { showSubDialog = false },
        subtitleTracks = subtitleTracks,
        remoteSubtitles = remoteSubtitles,
        searchingSubtitles = searchingSubtitles,
        searchQuery = subSearchQuery,
        onSearchQueryChange = { subSearchQuery = it },
        onSearchOnline = {
            scope.launch {
                searchingSubtitles = true
                subtitleError = null
                remoteSubtitles = container.subtitleService.searchSubtitles(
                    detail = detail,
                    episode = episode,
                    openSubtitlesApiKey = container.getOpenSubtitlesApiKey(),
                    subdlApiKey = container.getSubdlApiKey(),
                    customQuery = subSearchQuery
                )
                searchingSubtitles = false
            }
        },
        onSelectStreamTrack = { trackId ->
            activeCues = emptyList()
            lastSpokenCueIndex = -1
            lastSpokenText = ""
            ttsJob?.cancel()
            ttsJob = null
            PlatformTts.stop()
            controller?.selectSubtitleTrack(trackId)
        },
        onSelectRemoteSubtitle = { item ->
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
        },
        canTranslateGemini = false,
        translatingStatus = translatingStatus,
        onTranslateGemini = {},
        subtitleStyle = subtitleStyle,
        onStyleChange = { updated ->
            subtitleStyle = updated
            container.setSubtitleStyle(updated)
            controller?.setSubtitleStyle(updated)
        },
        onResetStyle = {
            val defaults = container.resetSubtitleStyle()
            subtitleStyle = defaults
            controller?.setSubtitleStyle(defaults)
        },
        voiceoverEnabled = voiceoverEnabled,
        onVoiceoverToggle = { enabled ->
            voiceoverEnabled = enabled
            if (!enabled) {
                PlatformTts.stop()
            } else {
                lastSpokenCueIndex = -1
            }
        },
        voiceoverVoiceId = voiceoverVoiceId,
        onVoiceoverVoiceChange = { id ->
            voiceoverVoiceId = id
            container.setTtsVoiceId(id)
        },
        voiceoverDuckingPercent = voiceoverDuckingPercent,
        onVoiceoverDuckingChange = { pct ->
            voiceoverDuckingPercent = pct
            container.setVoiceoverDuckingPercent(pct)
        },
        voiceoverRate = voiceoverRate,
        onVoiceoverRateChange = { rate ->
            voiceoverRate = rate
            container.setVoiceoverRate(rate)
        },
        subtitleError = subtitleError
    )
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    fun pad(v: Long) = if (v < 10) "0$v" else "$v"
    return if (h > 0) "${pad(h)}:${pad(m)}:${pad(s)}" else "${pad(m)}:${pad(s)}"
}

private fun formatTransferSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0 KB/s"
    val kb = bytesPerSec / 1024.0
    if (kb < 1024.0) return "${kb.toInt()} KB/s"
    val mbTenths = ((kb / 1024.0) * 10.0).toInt()
    return "${mbTenths / 10}.${mbTenths % 10} MB/s"
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    if (mb < 1.0) return "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    val mbTenths = (mb * 10.0).toInt()
    if (mb < 1024.0) return "${mbTenths / 10}.${mbTenths % 10} MB"
    val gbHundredths = ((mb / 1024.0) * 100.0).toInt()
    return "${gbHundredths / 100}.${(gbHundredths % 100).toString().padStart(2, '0')} GB"
}
