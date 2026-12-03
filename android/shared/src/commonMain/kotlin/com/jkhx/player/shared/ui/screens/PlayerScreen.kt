package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val scope = rememberCoroutineScope()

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

    var showControls by remember { mutableStateOf(true) }
    var showStreamDrawer by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }

    val progressId = "$providerId:${detail.slug}:${episode.id}"
    val historyId = "$providerId:${detail.slug}"

    fun saveProgressNow() {
        val pos = playbackState.positionMs
        val dur = playbackState.durationMs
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
        onDispose {
            saveProgressNow()
            controller?.release()
            PlatformOrientation.setLock(ScreenOrientationLock.UNLOCKED)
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
                onControllerReady = {
                    controller = it
                    it.setSpeed(playbackSpeed)
                },
                onStateChanged = { playbackState = it },
                onTracksChanged = { audio, subs ->
                    audioTracks = audio
                    subtitleTracks = subs
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (!useWebView) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showControls = !showControls }
            )
        }

        if (playbackState.isBuffering && playbackState.errorMessage == null) {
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
                horizontalArrangement = Arrangement.spacedBy(dimens.space28),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .safeDrawingPadding()
                    .padding(horizontal = dimens.space16, vertical = dimens.space8)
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
                    horizontalArrangement = Arrangement.spacedBy(dimens.space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showSpeedDialog = true }) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${playbackSpeed}x", color = Color.White)
                    }
                    if (audioTracks.isNotEmpty()) {
                        TextButton(onClick = { showAudioDialog = true }) {
                            Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.playerAudio, color = Color.White)
                        }
                    }
                    if (subtitleTracks.isNotEmpty()) {
                        TextButton(onClick = { showSubDialog = true }) {
                            Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.playerSubtitles, color = Color.White)
                        }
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
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                controller?.selectSubtitleTrack(0)
                                showSubDialog = false
                            }
                            .padding(vertical = 6.dp),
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
            confirmButton = { TextButton(onClick = { showSubDialog = false }) { Text(strings.close) } }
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
