package com.jkhx.player.shared.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.UIKitView
import com.jkhx.player.core.model.Subtitle
import com.jkhx.player.shared.IosPlayerBridgeHolder
import com.jkhx.player.shared.IosPlayerEventListener
import com.jkhx.player.shared.IosPlayerTrackInfo
import com.jkhx.player.shared.IosSubtitleItem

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
    val driver = IosPlayerBridgeHolder.playerDriver
    if (driver == null) {
        Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Text("iOS Player Driver not registered", color = Color.White)
        }
        return
    }

    key(url, useWebView, isEmbed) {
        val density = LocalDensity.current
        var latestState by remember { mutableStateOf(PlayerPlaybackState()) }
        val listener = remember {
            object : IosPlayerEventListener {
                override fun onStateChanged(
                    positionMs: Long,
                    durationMs: Long,
                    isPlaying: Boolean,
                    isBuffering: Boolean,
                    errorMessage: String?,
                    currentSubtitleText: String?
                ) {
                    latestState = latestState.copy(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        isPlaying = isPlaying,
                        isBuffering = isBuffering,
                        errorMessage = errorMessage,
                        currentSubtitleText = currentSubtitleText
                    )
                    onStateChanged(latestState)
                }

                override fun onBufferStatsChanged(
                    speedBytesPerSec: Long,
                    bufferedBytes: Long,
                    bufferPercent: Int
                ) {
                    latestState = latestState.copy(
                        cacheSpeedBytesPerSec = speedBytesPerSec,
                        bufferedBytes = bufferedBytes,
                        bufferPercent = bufferPercent
                    )
                    onStateChanged(latestState)
                }

                override fun onTracksChanged(
                    audioTracks: List<IosPlayerTrackInfo>,
                    subtitleTracks: List<IosPlayerTrackInfo>
                ) {
                    onTracksChanged(
                        audioTracks.map { PlayerTrack(it.id, it.title, it.language, it.isSelected) },
                        subtitleTracks.map { PlayerTrack(it.id, it.title, it.language, it.isSelected) }
                    )
                }
            }
        }

        val session = remember {
            driver.createSession(useWebView = useWebView, listener = listener).also { s ->
                val controller = object : SharedPlayerController {
                    override fun play() = s.play()
                    override fun pause() = s.pause()
                    override fun seekTo(positionMs: Long) = s.seekTo(positionMs)
                    override fun setSpeed(rate: Double) = s.setSpeed(rate)
                    override fun selectAudioTrack(trackId: Int) = s.selectAudioTrack(trackId)
                    override fun selectSubtitleTrack(trackId: Int) = s.selectSubtitleTrack(trackId)
                    override fun setAspectMode(mode: String) = s.setAspectMode(mode)
                    override fun setSubtitleStyle(style: SharedSubtitleStyle) = s.setSubtitleStyle(
                        scale = style.scale,
                        delaySec = style.delaySec,
                        verticalPos = style.verticalPos,
                        isBold = style.isBold,
                        textColorHex = style.textColorHex,
                        outlineEnabled = style.outlineEnabled,
                        outlineColorHex = style.outlineColorHex
                    )
                    override fun setVolume(percent: Double) = s.setVolume(percent)
                    override fun setScreenBrightness(value: Double) = s.setScreenBrightness(value)
                    override fun updateNowPlaying(title: String, subtitle: String, artworkUrl: String?) =
                        s.updateNowPlaying(title, subtitle, artworkUrl)
                    override fun addExternalSubtitle(pathOrUrl: String, title: String) =
                        s.addExternalSubtitle(pathOrUrl, title)
                    override fun release() = s.destroy()
                }
                onControllerReady(controller)
                s.load(
                    url = url,
                    headers = headers,
                    subtitles = subtitles.map {
                        IosSubtitleItem(
                            url = it.url,
                            label = it.label.ifBlank { it.language },
                            language = it.language
                        )
                    },
                    isEmbed = isEmbed,
                    startPositionMs = startPositionMs
                )
            }
        }

        UIKitView(
            factory = { session.containerView() },
            modifier = modifier.onSizeChanged { size ->
                if (size.width > 1 && size.height > 1) {
                    session.syncSurfaceSize(
                        widthPt = with(density) { size.width.toDp().value.toDouble() },
                        heightPt = with(density) { size.height.toDp().value.toDouble() }
                    )
                }
            },
            update = { view ->
                view.setNeedsLayout()
                view.layoutIfNeeded()
            },
            onRelease = {
                session.destroy()
            }
        )
    }
}
