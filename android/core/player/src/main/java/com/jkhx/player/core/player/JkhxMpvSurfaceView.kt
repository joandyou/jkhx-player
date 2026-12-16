package com.jkhx.player.core.player

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.util.AttributeSet
import android.util.Log
import androidx.media3.ui.AspectRatioFrameLayout
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.Utils
import java.util.Locale
import kotlin.math.roundToLong

enum class MpvHwdecMode(val key: String, val mpvValue: String) {
    AUTO_SAFE("auto_safe", "auto-safe"),
    SOFTWARE("software", "no"),
    MEDIACODEC_COPY("mediacodec_copy", "mediacodec-copy");

    companion object {
        fun fromKey(key: String?): MpvHwdecMode {
            return entries.firstOrNull { it.key == key } ?: AUTO_SAFE
        }
    }
}

data class MpvTrackInfo(
    val id: Int,
    val type: String,
    val name: String,
    val language: String? = null,
    val codec: String? = null,
    val isSelected: Boolean = false,
    val isExternal: Boolean = false
)

/**
 * SurfaceView bọc libmpv (MPV) làm engine giải mã phần mềm / đa nền tảng nội bộ cho JKHX Player.
 * Hỗ trợ phát 4K HEVC 10-bit / AV1 trên Waydroid (Linux) và đồng bộ cấu hình cho nhánh iOS (MPVKit).
 */
class JkhxMpvSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : BaseMPVView(context, attrs) {

    private var initialized = false
    private var destroyed = false
    private var hasQueuedInitialMedia = false
    private var lastMediaRequestKey: String? = null
    private var hwdecMode: MpvHwdecMode = MpvHwdecMode.AUTO_SAFE
    @Volatile
    private var pendingSeekMs: Long = -1L

    fun ensureInitialized() {
        if (initialized || destroyed) return
        Utils.copyAssets(context)
        initialize(
            configDir = context.filesDir.path,
            cacheDir = context.cacheDir.path
        )
        initialized = true
    }

    fun setHwdecMode(mode: MpvHwdecMode) {
        hwdecMode = mode
        if (initialized && !destroyed) {
            runCatching {
                mpv.setPropertyString("hwdec", mode.mpvValue)
            }.onFailure {
                Log.w(TAG, "Failed to update hwdec: ${it.message}")
            }
        }
    }

    fun loadMedia(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        proxyUrl: String? = null,
        forceReload: Boolean = false
    ) {
        if (destroyed || url.isBlank()) return
        ensureInitialized()

        val requestKey = buildMediaRequestKey(url, headers, proxyUrl)
        if (!forceReload && hasQueuedInitialMedia && requestKey == lastMediaRequestKey) {
            return
        }

        val effectiveStartMs = if (startPositionMs > 0L) startPositionMs else pendingSeekMs.coerceAtLeast(0L)
        pendingSeekMs = if (effectiveStartMs > 0L) effectiveStartMs else -1L

        applyHeaders(headers)
        applyProxy(proxyUrl)
        runCatching {
            if (effectiveStartMs > 0L) {
                val startSec = String.format(Locale.US, "+%.3f", effectiveStartMs / 1000.0)
                mpv.setPropertyString("start", startSec)
            } else {
                mpv.setPropertyString("start", "none")
            }
        }

        if (hasQueuedInitialMedia) {
            ensureSurfaceAttachedIfAlreadyAvailable()
            mpv.command("loadfile", url, "replace")
        } else {
            playFile(url)
            ensureSurfaceAttachedIfAlreadyAvailable()
            hasQueuedInitialMedia = true
        }
        lastMediaRequestKey = requestKey
        applyDefaultTrackSelection()
    }

    private fun ensureSurfaceAttachedIfAlreadyAvailable() {
        if (!initialized || destroyed) return
        val currentHolder = holder
        val currentSurface = currentHolder.surface ?: return
        if (!currentSurface.isValid) return
        runCatching {
            surfaceCreated(currentHolder)
        }.onFailure {
            Log.w(TAG, "Failed to attach MPV surface: ${it.message}")
        }
    }

    private fun applyDefaultTrackSelection() {
        runCatching {
            mpv.setPropertyString("aid", "auto")
            mpv.setPropertyString("sid", "auto")
            mpv.setPropertyBoolean("sub-visibility", true)
        }
    }

    private fun applyHeaders(headers: Map<String, String>) {
        var userAgent: String? = null
        var referrer: String? = null
        val extraHeaders = mutableListOf<String>()
        headers.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .sortedWith(compareBy({ it.key.lowercase(Locale.ROOT) }, { it.value }))
            .forEach { (k, v) ->
                val cleanKey = k.trim()
                val cleanVal = v.trim()
                when (cleanKey.lowercase(Locale.ROOT)) {
                    "user-agent" -> userAgent = cleanVal
                    "referer", "referrer" -> referrer = cleanVal
                    else -> extraHeaders.add("$cleanKey: $cleanVal")
                }
            }
        runCatching {
            mpv.setPropertyString("user-agent", userAgent ?: "")
            mpv.setPropertyString("referrer", referrer ?: "")
            mpv.setPropertyString("http-header-fields", extraHeaders.joinToString(separator = ","))
        }
    }

    private fun applyProxy(proxyUrl: String?) {
        runCatching {
            if (!proxyUrl.isNullOrBlank()) {
                mpv.setPropertyString("http-proxy", proxyUrl)
            } else {
                mpv.setPropertyString("http-proxy", "")
            }
        }
    }

    fun setPaused(paused: Boolean) {
        if (!initialized || destroyed) return
        runCatching { mpv.setPropertyBoolean("pause", paused) }
    }

    fun isPlayingNow(): Boolean {
        if (!initialized || destroyed) return false
        return runCatching { mpv.getPropertyBoolean("pause") == false }.getOrDefault(false)
    }

    fun isBufferingNow(): Boolean {
        if (!initialized || destroyed) return false
        return runCatching {
            val pausedForCache = mpv.getPropertyBoolean("paused-for-cache") == true
            val coreIdle = mpv.getPropertyBoolean("core-idle") == true
            val eof = mpv.getPropertyBoolean("eof-reached") == true
            val paused = mpv.getPropertyBoolean("pause") == true
            pausedForCache || (coreIdle && !eof && !paused)
        }.getOrDefault(false)
    }

    fun hasLoadFailedNow(): Boolean {
        if (!initialized || destroyed || !hasQueuedInitialMedia) return false
        if (durationMs() > 0L || currentPositionMs() > 0L) return false
        return runCatching {
            val coreIdle = mpv.getPropertyBoolean("core-idle") == true
            val pausedForCache = mpv.getPropertyBoolean("paused-for-cache") == true
            val eof = mpv.getPropertyBoolean("eof-reached") == true
            val paused = mpv.getPropertyBoolean("pause") == true
            coreIdle && !pausedForCache && (eof || !paused)
        }.getOrDefault(false)
    }

    fun isEofReachedNow(): Boolean {
        if (!initialized || destroyed) return false
        return runCatching { mpv.getPropertyBoolean("eof-reached") == true }.getOrDefault(false)
    }

    fun seekToMs(positionMs: Long) {
        if (destroyed) return
        val safeMs = positionMs.coerceAtLeast(0L)
        if (!initialized || durationMs() <= 0L) {
            pendingSeekMs = safeMs
            return
        }
        pendingSeekMs = -1L
        val seconds = safeMs / 1000.0
        runCatching { mpv.setPropertyDouble("time-pos", seconds) }
    }

    fun consumePendingSeekIfReady() {
        val targetMs = pendingSeekMs
        if (targetMs < 0L || !initialized || destroyed) return
        if (durationMs() <= 0L) return
        pendingSeekMs = -1L
        val cur = currentPositionMs()
        if (cur < 2_000L || cur < targetMs - 3_000L) {
            val seconds = targetMs.coerceAtLeast(0L) / 1000.0
            runCatching { mpv.setPropertyDouble("time-pos", seconds) }
        }
    }

    fun getVolumeNormalized(): Float {
        if (!initialized || destroyed) return 1.0f
        return runCatching {
            val vol = mpv.getPropertyDouble("volume") ?: 100.0
            (vol / 100.0).toFloat().coerceIn(0f, 1f)
        }.getOrDefault(1.0f)
    }

    fun setVolumeNormalized(volume: Float) {
        if (!initialized || destroyed) return
        val mpvVol = (volume.coerceIn(0f, 1f) * 100.0)
        runCatching { mpv.setPropertyDouble("volume", mpvVol) }
    }

    fun setSubtitleVisibility(visible: Boolean) {
        if (!initialized || destroyed) return
        runCatching { mpv.setPropertyBoolean("sub-visibility", visible) }
    }

    fun currentPositionMs(): Long {
        if (!initialized || destroyed) return 0L
        return runCatching {
            val sec = mpv.getPropertyDouble("time-pos/full")
                ?: mpv.getPropertyDouble("time-pos")
                ?: 0.0
            (sec * 1000.0).roundToLong().coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun durationMs(): Long {
        if (!initialized || destroyed) return 0L
        return runCatching {
            val sec = mpv.getPropertyDouble("duration/full")
                ?: mpv.getPropertyDouble("duration")
                ?: 0.0
            (sec * 1000.0).roundToLong().coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!initialized || destroyed) return
        runCatching { mpv.setPropertyDouble("speed", speed.toDouble()) }
    }

    fun getTracks(trackType: String): List<MpvTrackInfo> {
        if (!initialized || destroyed) return emptyList()
        return runCatching {
            val count = mpv.getPropertyInt("track-list/count") ?: 0
            if (count <= 0) return@runCatching emptyList()
            val selectedId = when (trackType) {
                "audio" -> mpv.getPropertyString("aid")?.toIntOrNull()
                    ?: mpv.getPropertyInt("current-tracks/audio/id")
                "sub" -> mpv.getPropertyString("sid")?.toIntOrNull()
                    ?: mpv.getPropertyInt("current-tracks/sub/id")
                else -> null
            }
            val result = mutableListOf<MpvTrackInfo>()
            for (i in 0 until count) {
                val type = mpv.getPropertyString("track-list/$i/type")?.lowercase(Locale.ROOT) ?: continue
                if (type != trackType) continue
                val id = mpv.getPropertyInt("track-list/$i/id") ?: continue
                val lang = mpv.getPropertyString("track-list/$i/lang")?.trim()?.takeIf { it.isNotBlank() }
                val title = mpv.getPropertyString("track-list/$i/title")?.trim()?.takeIf { it.isNotBlank() }
                val codec = mpv.getPropertyString("track-list/$i/codec")?.trim()?.takeIf { it.isNotBlank() }
                val selectedByFlag = mpv.getPropertyBoolean("track-list/$i/selected") == true
                val external = mpv.getPropertyBoolean("track-list/$i/external") == true
                val isSelected = (selectedId != null && selectedId == id) || selectedByFlag
                val displayName = title ?: lang ?: "Track #$id"
                result.add(
                    MpvTrackInfo(
                        id = id,
                        type = type,
                        name = displayName,
                        language = lang,
                        codec = codec,
                        isSelected = isSelected,
                        isExternal = external
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    fun selectAudioTrack(id: Int): Boolean {
        if (!initialized || destroyed) return false
        return runCatching {
            mpv.setPropertyInt("aid", id)
            true
        }.getOrDefault(false)
    }

    fun selectSubtitleTrack(id: Int): Boolean {
        if (!initialized || destroyed) return false
        return runCatching {
            mpv.setPropertyBoolean("sub-visibility", true)
            mpv.setPropertyInt("sid", id)
            true
        }.getOrDefault(false)
    }

    fun disableSubtitles(): Boolean {
        if (!initialized || destroyed) return false
        return runCatching {
            mpv.setPropertyString("sid", "no")
            mpv.setPropertyBoolean("sub-visibility", false)
            true
        }.getOrDefault(false)
    }

    fun addExternalSubtitle(url: String, title: String? = null, language: String? = null): Boolean {
        if (!initialized || destroyed || url.isBlank()) return false
        return runCatching {
            val safeTitle = title?.takeIf { it.isNotBlank() }
            val safeLang = language?.takeIf { it.isNotBlank() }
            when {
                safeTitle != null && safeLang != null -> mpv.command("sub-add", url, "select", safeTitle, safeLang)
                safeTitle != null -> mpv.command("sub-add", url, "select", safeTitle)
                else -> mpv.command("sub-add", url, "select")
            }
            mpv.setPropertyBoolean("sub-visibility", true)
            true
        }.getOrDefault(false)
    }

    fun setAspectRatioMode(resizeMode: Int) {
        if (!initialized || destroyed) return
        runCatching {
            when (resizeMode) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyDouble("panscan", 1.0)
                }
                AspectRatioFrameLayout.RESIZE_MODE_FILL -> {
                    mpv.setPropertyString("keepaspect", "no")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
                else -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyDouble("panscan", 0.0)
                }
            }
        }
    }

    @Volatile
    private var lastSampleRxBytes: Long = -1L

    @Volatile
    private var lastSampleRxTimeMs: Long = 0L

    @Volatile
    private var cachedOsSpeedBytesPerSec: Long = 0L

    fun getCacheSpeedBytesPerSec(): Long {
        val now = System.currentTimeMillis()
        val curRx = TrafficStats.getUidRxBytes(Process.myUid()).takeIf { it >= 0L } ?: 0L
        if (lastSampleRxBytes < 0L || lastSampleRxTimeMs <= 0L) {
            lastSampleRxBytes = curRx
            lastSampleRxTimeMs = now
        } else {
            val dtMs = now - lastSampleRxTimeMs
            if (dtMs >= 350L) {
                val delta = (curRx - lastSampleRxBytes).coerceAtLeast(0L)
                cachedOsSpeedBytesPerSec = (delta * 1000L) / dtMs
                lastSampleRxBytes = curRx
                lastSampleRxTimeMs = now
            }
        }
        val mpvSpeed = if (!initialized || destroyed) 0L else runCatching {
            (mpv.getPropertyInt("cache-speed") ?: 0).toLong().coerceAtLeast(0L)
        }.getOrDefault(0L)
        return if (mpvSpeed > 0L) mpvSpeed else cachedOsSpeedBytesPerSec
    }

    fun getBufferedDurationMs(): Long {
        if (!initialized || destroyed) return 0L
        return runCatching {
            val sec = mpv.getPropertyDouble("demuxer-cache-duration") ?: 0.0
            (sec * 1000.0).toLong().coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun getBufferedBytes(): Long {
        if (!initialized || destroyed) return 0L
        return runCatching {
            (mpv.getPropertyInt("demuxer-cache-state/fw-bytes") ?: 0).toLong().coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun safeDestroy() {
        if (destroyed) return
        destroyed = true
        if (initialized) {
            runCatching {
                destroy()
            }.onFailure {
                Log.w(TAG, "Error destroying MPV view: ${it.message}")
            }
            initialized = false
        }
    }

    override fun initOptions() {
        mpv.setOptionString("profile", "fast")
        mpv.setOptionString("vo", "gpu")
        mpv.setOptionString("gpu-context", "android")
        mpv.setOptionString("opengl-es", "yes")
        mpv.setOptionString("hwdec", hwdecMode.mpvValue)
        mpv.setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
        mpv.setOptionString("vd-lavc-threads", "0")
        mpv.setOptionString("ao", "audiotrack,opensles")
        mpv.setOptionString("audio-set-media-role", "yes")
        mpv.setOptionString("tls-verify", "no")
        mpv.setOptionString("network-timeout", "180")
        mpv.setOptionString("demuxer-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=10")
        mpv.setOptionString("demuxer-max-bytes", "${64 * 1024 * 1024}")
        mpv.setOptionString("demuxer-max-back-bytes", "${32 * 1024 * 1024}")
        mpv.setOptionString("keep-open", "yes")
        mpv.setOptionString("softvol", "yes")
        mpv.setOptionString("sub-ass-override", "no")
        mpv.setOptionString("sub-font", "Roboto")
        mpv.setOptionString("sub-use-margins", "yes")
        mpv.setOptionString("sub-ass-force-margins", "yes")
    }

    override fun postInitOptions() {
        mpv.setOptionString("save-position-on-quit", "no")
    }

    override fun observeProperties() {
        // Tiến độ & trạng thái được polling qua Coroutine trong PlayerScreen để đồng bộ thống nhất với ExoPlayer.
    }

    private fun buildMediaRequestKey(url: String, headers: Map<String, String>, proxyUrl: String?): String {
        val normalizedHeaders = headers.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .sortedWith(compareBy({ it.key.lowercase(Locale.ROOT) }, { it.value }))
            .joinToString(separator = "|") { "${it.key.trim()}:${it.value.trim()}" }
        return "$url#$normalizedHeaders#${proxyUrl.orEmpty()}"
    }

    companion object {
        private const val TAG = "JkhxMpvSurfaceView"
    }
}
