package com.jkhx.player.shared.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.jkhx.player.core.model.Subtitle

data class PlayerTrack(
    val id: Int,
    val title: String,
    val language: String?,
    val isSelected: Boolean
)

data class PlayerPlaybackState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val errorMessage: String? = null
)

interface SharedPlayerController {
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(rate: Double)
    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun setAspectMode(mode: String)
    fun setSubtitleStyle(scale: Double, delaySec: Double)
    fun setVolume(percent: Double)
    fun setScreenBrightness(value: Double)
    fun updateNowPlaying(title: String, subtitle: String, artworkUrl: String?)
    fun addExternalSubtitle(pathOrUrl: String, title: String)
    fun release()
}

@Composable
expect fun PlatformPlayerSurface(
    url: String,
    headers: Map<String, String>,
    subtitles: List<Subtitle>,
    isEmbed: Boolean,
    useWebView: Boolean,
    startPositionMs: Long,
    onControllerReady: (SharedPlayerController) -> Unit,
    onStateChanged: (PlayerPlaybackState) -> Unit,
    onTracksChanged: (audio: List<PlayerTrack>, subs: List<PlayerTrack>) -> Unit,
    modifier: Modifier = Modifier
)
