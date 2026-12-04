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
    val errorMessage: String? = null,
    val currentSubtitleText: String? = null,
    val cacheSpeedBytesPerSec: Long = 0L,
    val bufferedBytes: Long = 0L,
    val bufferPercent: Int = 0
)

data class SharedSubtitleStyle(
    val scale: Double = 1.0,
    val delaySec: Double = 0.0,
    val verticalPos: Int = 95,
    val isBold: Boolean = false,
    val textColorHex: String = "#FFFFFFFF",
    val outlineEnabled: Boolean = true,
    val outlineColorHex: String = "#FF000000"
)

interface SharedPlayerController {
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(rate: Double)
    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun setAspectMode(mode: String)
    fun setSubtitleStyle(style: SharedSubtitleStyle)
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
