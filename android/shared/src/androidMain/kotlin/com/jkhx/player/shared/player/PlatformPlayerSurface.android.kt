package com.jkhx.player.shared.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.jkhx.player.core.model.Subtitle

@Composable
actual fun PlatformPlayerSurface(
    url: String,
    headers: Map<String, String>,
    subtitles: List<Subtitle>,
    isEmbed: Boolean,
    useWebView: Boolean,
    startPositionMs: Long,
    onControllerReady: (SharedPlayerController) -> Unit,
    onStateChanged: (PlayerPlaybackState) -> Unit,
    onTracksChanged: (audio: List<PlayerTrack>, subs: List<PlayerTrack>) -> Unit,
    modifier: Modifier
) {
    LaunchedEffect(url, useWebView) {
        onControllerReady(object : SharedPlayerController {
            override fun play() {}
            override fun pause() {}
            override fun seekTo(positionMs: Long) {}
            override fun setSpeed(rate: Double) {}
            override fun selectAudioTrack(trackId: Int) {}
            override fun selectSubtitleTrack(trackId: Int) {}
            override fun setAspectMode(mode: String) {}
            override fun setSubtitleStyle(scale: Double, delaySec: Double) {}
            override fun setVolume(percent: Double) {}
            override fun setScreenBrightness(value: Double) {}
            override fun updateNowPlaying(title: String, subtitle: String, artworkUrl: String?) {}
            override fun addExternalSubtitle(pathOrUrl: String, title: String) {}
            override fun release() {}
        })
        onStateChanged(PlayerPlaybackState(isBuffering = false))
    }
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Text("Android native player handled by :app", color = Color.White)
    }
}
