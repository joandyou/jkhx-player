package com.jkhx.player.shared

import com.jkhx.player.plugin.runtime.IosQuickJsDriver
import com.jkhx.player.plugin.runtime.IosQuickJsRegistry
import com.jkhx.player.plugin.runtime.NativeBridgeCallback
import com.jkhx.player.plugin.runtime.PlatformWebviewSniffer

interface IosQuickJsSwiftDriver {
    fun createRuntime(memLimit: Long, stackSize: Long): Long
    fun destroyRuntime(rtPtr: Long)
    fun createContext(rtPtr: Long): Long
    fun destroyContext(ctxPtr: Long)
    fun setTimeout(rtPtr: Long, timeoutMs: Long)
    fun eval(ctxPtr: Long, script: String, filename: String): String?
    fun registerBridge(ctxPtr: Long, onNativeCall: (String, String) -> String)
}

interface IosSnifferSwiftDriver {
    suspend fun sniff(
        url: String,
        injectJs: String,
        timeoutMs: Long,
        headers: Map<String, String>
    ): String?
}

fun registerIosPluginDrivers(
    quickJsDriver: IosQuickJsSwiftDriver,
    snifferDriver: IosSnifferSwiftDriver
) {
    IosQuickJsRegistry.driver = object : IosQuickJsDriver {
        override fun createRuntime(memLimit: Long, stackSize: Long): Long =
            quickJsDriver.createRuntime(memLimit, stackSize)

        override fun destroyRuntime(rtPtr: Long) =
            quickJsDriver.destroyRuntime(rtPtr)

        override fun createContext(rtPtr: Long): Long =
            quickJsDriver.createContext(rtPtr)

        override fun destroyContext(ctxPtr: Long) =
            quickJsDriver.destroyContext(ctxPtr)

        override fun setTimeout(rtPtr: Long, timeoutMs: Long) =
            quickJsDriver.setTimeout(rtPtr, timeoutMs)

        override fun eval(ctxPtr: Long, script: String, filename: String): String? =
            quickJsDriver.eval(ctxPtr, script, filename)

        override fun registerBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback) =
            quickJsDriver.registerBridge(ctxPtr) { action, payload ->
                bridgeHandler.onNativeCall(action, payload)
            }
    }

    IosQuickJsRegistry.webviewSniffer = object : PlatformWebviewSniffer {
        override suspend fun sniff(
            url: String,
            injectJs: String,
            timeoutMs: Long,
            headers: Map<String, String>
        ): String? = snifferDriver.sniff(url, injectJs, timeoutMs, headers)
    }
}

fun registerIosOrientationHandler(callback: (String) -> Unit) {
    com.jkhx.player.shared.platform.PlatformOrientation.registerIosHandler(callback)
}

data class IosPlayerTrackInfo(
    val id: Int,
    val title: String,
    val language: String?,
    val isSelected: Boolean
)

data class IosSubtitleItem(
    val url: String,
    val label: String,
    val language: String
)

interface IosPlayerEventListener {
    fun onStateChanged(
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        isBuffering: Boolean,
        errorMessage: String?,
        currentSubtitleText: String?
    )

    fun onBufferStatsChanged(
        speedBytesPerSec: Long,
        bufferedBytes: Long,
        bufferPercent: Int
    )

    fun onTracksChanged(
        audioTracks: List<IosPlayerTrackInfo>,
        subtitleTracks: List<IosPlayerTrackInfo>
    )
}

interface IosPlayerSessionHandle {
    fun containerView(): platform.UIKit.UIView
    fun load(
        url: String,
        headers: Map<String, String>,
        subtitles: List<IosSubtitleItem>,
        isEmbed: Boolean,
        startPositionMs: Long
    )
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(rate: Double)
    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun setAspectMode(mode: String)
    fun setSubtitleStyle(
        scale: Double,
        delaySec: Double,
        verticalPos: Int,
        isBold: Boolean,
        textColorHex: String,
        outlineEnabled: Boolean,
        outlineColorHex: String
    )
    fun setVolume(percent: Double)
    fun setScreenBrightness(value: Double)
    fun updateNowPlaying(title: String, subtitle: String, artworkUrl: String?)
    fun addExternalSubtitle(pathOrUrl: String, title: String)
    fun syncSurfaceSize(widthPt: Double, heightPt: Double)
    fun destroy()
}

interface IosPlayerSwiftDriver {
    fun createSession(
        useWebView: Boolean,
        listener: IosPlayerEventListener
    ): IosPlayerSessionHandle
}

interface IosLocalProxySwiftDriver {
    fun proxify(url: String, headers: Map<String, String>): String
    fun statusText(): String
}

internal object IosPlayerBridgeHolder {
    var playerDriver: IosPlayerSwiftDriver? = null
    var proxyDriver: IosLocalProxySwiftDriver? = null
}

fun registerIosPlayerAndProxyDrivers(
    playerDriver: IosPlayerSwiftDriver,
    proxyDriver: IosLocalProxySwiftDriver
) {
    IosPlayerBridgeHolder.playerDriver = playerDriver
    IosPlayerBridgeHolder.proxyDriver = proxyDriver
}

interface IosTtsSpeakingListener {
    fun onSpeakingChanged(isSpeaking: Boolean)
}

interface IosTtsSwiftDriver {
    fun speak(text: String, language: String, rate: Double)
    fun playAudioBytes(bytes: ByteArray)
    fun stop()
    fun setSpeakingListener(listener: IosTtsSpeakingListener?)
}

internal object IosTtsBridgeHolder {
    var driver: IosTtsSwiftDriver? = null
}

fun registerIosTtsDriver(driver: IosTtsSwiftDriver) {
    IosTtsBridgeHolder.driver = driver
}

interface IosGoogleAuthCallback {
    fun onSuccess(email: String, accessToken: String, refreshToken: String)
    fun onError(message: String)
}

interface IosGoogleAuthSwiftDriver {
    fun signIn(clientId: String, callback: IosGoogleAuthCallback)
}

internal object IosGoogleAuthBridgeHolder {
    var driver: IosGoogleAuthSwiftDriver? = null
}

fun registerIosGoogleAuthDriver(driver: IosGoogleAuthSwiftDriver) {
    IosGoogleAuthBridgeHolder.driver = driver
}
