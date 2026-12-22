package com.jkhx.player.core.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.model.PlayerError
import com.jkhx.player.core.model.Subtitle
import com.jkhx.player.core.network.HttpBridgeClient
import okhttp3.OkHttpClient
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit

import okhttp3.ResponseBody
import okio.BufferedSource
import okio.ByteString

data class VideoTrackOption(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val bitrate: Int,
    val isSelected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int
)

data class SubtitleTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val isSelected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int
)

data class AudioTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val channelCount: Int,
    val sampleRate: Int,
    val bitrate: Int,
    val mimeType: String?,
    val roleFlags: Int,
    val isSelected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int
)

data class BufferedStats(
    val bufferedDurationMs: Long,
    val bufferedBytes: Long,
    val progress: Float
)

class ExoPlayerManager(
    private val context: Context
) {
    companion object {
        const val DEFAULT_ANDROID_UA = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        private val PNG_MAGIC = ByteString.of(0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(), 0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte())
        private val IEND_MAGIC = ByteString.of(0x49.toByte(), 0x45.toByte(), 0x4E.toByte(), 0x44.toByte())

        /**
         * Hook tổng quát cho phép gắn OkHttp Interceptor động theo URL phát
         * (ví dụ: plugin CloudStream dùng getVideoInterceptor cho URL nội bộ như hydrax-relay.internal).
         */
        @Volatile
        var videoInterceptorProvider: ((String) -> okhttp3.Interceptor?)? = null
    }

    private val okHttpClient: OkHttpClient = run {
        val trustAllCerts = arrayOf<javax.net.ssl.TrustManager>(
            object : javax.net.ssl.X509TrustManager {
                override fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
            }
        )
        val sslSocketFactory = try {
            val sslContext = javax.net.ssl.SSLContext.getInstance("TLS").apply {
                init(null, trustAllCerts, java.security.SecureRandom())
            }
            sslContext.socketFactory
        } catch (_: Exception) {
            null
        }

        val builder = OkHttpClient.Builder()
            .hostnameVerifier { _, _ -> true }
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> =
                    okhttp3.Dns.SYSTEM.lookup(hostname).sortedBy { it is java.net.Inet6Address }
            })
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .proxySelector(object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> {
                    val proxy = HttpBridgeClient.globalProxyProvider?.invoke()
                    val shouldProxy = proxy != null && if (HttpBridgeClient.isGlobalProxyMode()) {
                        useProxyForCurrentStream && HttpBridgeClient.shouldUseProxyForHost(uri?.host)
                    } else {
                        useProxyForCurrentStream || HttpBridgeClient.shouldUseProxyForHost(uri?.host)
                    }
                    return if (shouldProxy) listOf(proxy!!) else listOf(Proxy.NO_PROXY)
                }
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {}
            })
            .proxyAuthenticator(HttpBridgeClient.buildGlobalProxyAuthenticator())

        if (sslSocketFactory != null) {
            builder.sslSocketFactory(sslSocketFactory, trustAllCerts[0] as javax.net.ssl.X509TrustManager)
        }

        builder.addInterceptor { chain ->
            val origReq = chain.request()
            val origBuilder = origReq.newBuilder()
            var modified = false

            // Đảm bảo không bao giờ bị đúp User-Agent ở tầng OkHttp network
            val uaList = origReq.headers("User-Agent")
            if (uaList.size > 1) {
                origBuilder.removeHeader("User-Agent")
                origBuilder.header("User-Agent", uaList.last())
                modified = true
            }

            val request = if (modified) origBuilder.build() else origReq
            val response = chain.proceed(request)
            val body = response.body
            if (response.isSuccessful && body != null) {
                val contentType = response.header("Content-Type")?.lowercase() ?: ""
                val reqUrl = request.url.toString().lowercase()
                val isMediaUrl = reqUrl.contains(".m3u8") || reqUrl.contains(".ts") || reqUrl.contains("/s/") || reqUrl.contains("/m/") || reqUrl.contains("/hls")
                val isHtmlContentType = isMediaUrl && contentType.contains("text/html")

                // Bỏ qua kiểm tra giải mã ảnh PNG đối với URL relay nội bộ (như hydrax-relay.internal)
                // và chỉ đọc thử byte đầu với các phân đoạn có thể bị ngụy trang PNG hoặc Content-Type: text/html.
                val shouldProbePng = !reqUrl.contains(".internal") &&
                    (isMediaUrl || contentType.contains("image") || contentType.contains("octet-stream"))
                if (isHtmlContentType || shouldProbePng) {
                    val source = body.source()
                    if (isHtmlContentType) {
                        source.request(128)
                        val peekLen = minOf(source.buffer.size, 128L)
                        val head = if (peekLen > 0L) {
                            source.buffer.clone().readUtf8(peekLen)
                                .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                                .lowercase()
                        } else {
                            ""
                        }
                        val isActualHtml = head.startsWith("<!doctype") ||
                            head.startsWith("<html") ||
                            head.startsWith("<head") ||
                            head.startsWith("<body") ||
                            head.startsWith("<title") ||
                            head.startsWith("<script") ||
                            head.startsWith("<meta")
                        if (isActualHtml) {
                            android.util.Log.w("ExoPlayerManager", "Blocked real HTML response for media URL: ${request.url}")
                            throw java.io.IOException("Máy chủ video trả về nội dung HTML (Cloudflare WAF / Anti-bot) thay vì dữ liệu luồng video")
                        }
                    }

                    // Phát hiện phân đoạn media bị ngụy trang bằng header ảnh PNG để chống leech
                    if (shouldProbePng && source.request(8) && source.buffer.rangeEquals(0, PNG_MAGIC) && source.request(128)) {
                        val iendIdx = source.buffer.indexOf(IEND_MAGIC)
                        if (iendIdx in 0..128) {
                            val skipBytes = iendIdx + 8 // 4 bytes 'IEND' + 4 bytes CRC
                            source.skip(skipBytes)
                            val originalLength = body.contentLength()
                            val newLength = if (originalLength >= skipBytes) originalLength - skipBytes else -1L
                            val unmaskedBody = object : ResponseBody() {
                                override fun contentType() = body.contentType()
                                override fun contentLength() = newLength
                                override fun source(): BufferedSource = source
                            }
                            return@addInterceptor response.newBuilder().body(unmaskedBody).build()
                        }
                    }
                    // Giữ lại chính BufferedSource đã gọi request(...) để không làm mất các byte đầu
                    // (ví dụ header MPEG-TS 0x47 hoặc MP4 ftyp) nếu ResponseBody gốc tạo Source mới mỗi lần gọi source().
                    val preservedBody = object : ResponseBody() {
                        override fun contentType() = body.contentType()
                        override fun contentLength() = body.contentLength()
                        override fun source(): BufferedSource = source
                    }
                    return@addInterceptor response.newBuilder().body(preservedBody).build()
                }
            }
            response
        }
        .build()
    }
    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null

    val bandwidthMeter: DefaultBandwidthMeter by lazy {
        DefaultBandwidthMeter.Builder(context).build()
    }
    private var bytesTransferredInWindow = 0L
    private var lastTransferWindowTimestamp = System.currentTimeMillis()
    var currentDownloadSpeedBytesPerSec: Long = 0L
        private set

    private val internalTransferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            bandwidthMeter.onTransferInitializing(source, dataSpec, isNetwork)
        }

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            bandwidthMeter.onTransferStart(source, dataSpec, isNetwork)
        }

        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            bandwidthMeter.onBytesTransferred(source, dataSpec, isNetwork, bytesTransferred)
            bytesTransferredInWindow += bytesTransferred
            val now = System.currentTimeMillis()
            val elapsed = now - lastTransferWindowTimestamp
            if (elapsed >= 400) {
                currentDownloadSpeedBytesPerSec = (bytesTransferredInWindow * 1000L) / elapsed
                bytesTransferredInWindow = 0L
                lastTransferWindowTimestamp = now
            }
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            bandwidthMeter.onTransferEnd(source, dataSpec, isNetwork)
            val now = System.currentTimeMillis()
            val elapsed = now - lastTransferWindowTimestamp
            if (elapsed > 0 && bytesTransferredInWindow > 0) {
                currentDownloadSpeedBytesPerSec = (bytesTransferredInWindow * 1000L) / elapsed
            }
        }
    }

    @Volatile
    var activeMpvDelegate: JkhxMpvSurfaceView? = null

    @Volatile
    var useProxyForCurrentStream: Boolean = true

    var onSeekCallback: ((Long) -> Unit)? = null

    val player: ExoPlayer
        get() = exoPlayer ?: initializePlayer()

    fun initializePlayer(): ExoPlayer {
        if (exoPlayer == null) {
            trackSelector = DefaultTrackSelector(context).apply {
                parameters = buildUponParameters()
                    .setPreferredTextLanguage("vi")
                    .setSelectUndeterminedTextLanguage(true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
            }
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15_000,
                    /* maxBufferMs = */ 50_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000
                )
                .setBackBuffer(
                    /* backBufferDurationMs = */ 10_000,
                    /* retainBackBufferFromKeyframe = */ true
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(context)
                .setEnableDecoderFallback(true)
                .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

            exoPlayer = ExoPlayer.Builder(context, renderersFactory)
                .setTrackSelector(trackSelector!!)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bandwidthMeter)
                .build().apply {
                    playWhenReady = true
                    repeatMode = Player.REPEAT_MODE_OFF
                }
        }
        return exoPlayer!!
    }

    fun getDownloadSpeedBytesPerSec(): Long {
        activeMpvDelegate?.let { mpv ->
            return mpv.getCacheSpeedBytesPerSec()
        }
        val now = System.currentTimeMillis()
        val elapsed = now - lastTransferWindowTimestamp
        if (elapsed > 2500L && bytesTransferredInWindow == 0L) {
            currentDownloadSpeedBytesPerSec = 0L
        } else if (elapsed in 100L..2500L && bytesTransferredInWindow > 0L && currentDownloadSpeedBytesPerSec == 0L) {
            currentDownloadSpeedBytesPerSec = (bytesTransferredInWindow * 1000L) / elapsed
        }
        return currentDownloadSpeedBytesPerSec
    }

    fun getDownloadSpeedFormatted(): String {
        return formatSpeed(getDownloadSpeedBytesPerSec())
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kb = bytesPerSec / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(java.util.Locale.US, "%.1f MB/s", mb)
        } else {
            String.format(java.util.Locale.US, "%d KB/s", kb.toLong())
        }
    }

    fun getBufferedStats(targetBufferMs: Long = 15_000L): BufferedStats {
        activeMpvDelegate?.let { mpv ->
            val bufferedDurationMs = mpv.getBufferedDurationMs()
            val bufferedBytes = mpv.getBufferedBytes()
            val progress = (bufferedDurationMs.toFloat() / targetBufferMs.toFloat()).coerceIn(0f, 1f)
            return BufferedStats(
                bufferedDurationMs = bufferedDurationMs,
                bufferedBytes = bufferedBytes,
                progress = progress
            )
        }
        val p = exoPlayer ?: return BufferedStats(0L, 0L, 0f)
        val bufferedDurationMs = p.totalBufferedDuration.coerceAtLeast(0L)
        val videoBitrate = p.videoFormat?.bitrate?.takeIf { it > 0 }
            ?: p.currentTracks.groups.asSequence()
                .filter { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
                .map { it.bitrate }
                .firstOrNull { it > 0 }
            ?: (bandwidthMeter.bitrateEstimate.takeIf { it > 0L }?.toInt() ?: 2_500_000)

        val bufferedBytes = (bufferedDurationMs * (videoBitrate / 8L)) / 1000L
        val progress = (bufferedDurationMs.toFloat() / targetBufferMs.toFloat()).coerceIn(0f, 1f)
        return BufferedStats(
            bufferedDurationMs = bufferedDurationMs,
            bufferedBytes = bufferedBytes,
            progress = progress
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024L
            "$kb KB"
        }
    }

    private var currentStream: EpisodeStream? = null
    private val dynamicSubtitles = mutableListOf<Subtitle>()
    private var currentMediaSourceFactory: MediaSource.Factory? = null
    var subtitleOffsetMs: Long = 0L
    private var isTorrentCuesDisabled: Boolean = false

    fun prepareStream(
        stream: EpisodeStream,
        startPositionMs: Long = 0L,
        enableCuesSeek: Boolean = (startPositionMs > 0L),
        preserveDynamicSubtitles: Boolean = false
    ) {
        val player = initializePlayer()
        player.stop()
        currentStream = stream
        if (!preserveDynamicSubtitles) {
            dynamicSubtitles.clear()
            subtitleOffsetMs = 0L
        }
        bytesTransferredInWindow = 0L
        currentDownloadSpeedBytesPerSec = 0L
        lastTransferWindowTimestamp = System.currentTimeMillis()

        // Configure custom DataSourceFactory with spoofed headers (Referer, User-Agent, Origin, Cookie)
        // Wrapped in DefaultDataSource.Factory to support data:, file:, and http(s): streams
        val requestHeaders = HashMap(stream.headers)
        val streamUrlStr = stream.url
        if (!requestHeaders.containsKey("Cookie") && (streamUrlStr.startsWith("http://") || streamUrlStr.startsWith("https://"))) {
            try {
                val cookieManager = android.webkit.CookieManager.getInstance()
                val cookies = cookieManager.getCookie(streamUrlStr)
                    ?: requestHeaders["Referer"]?.let { cookieManager.getCookie(it) }
                if (!cookies.isNullOrBlank()) {
                    requestHeaders["Cookie"] = cookies
                }
            } catch (_: Exception) {}
        }

        // Lấy User-Agent từ stream headers (nếu addon chỉ định) hoặc dùng User-Agent chuẩn di động Android
        val customUserAgent = requestHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value

        val finalUserAgent = if (!customUserAgent.isNullOrBlank()) {
            customUserAgent
        } else {
            DEFAULT_ANDROID_UA
        }

        // BẮT BUỘC: Xóa tất cả các biến thể của "User-Agent" khỏi requestHeaders
        // Lý do: OkHttpDataSource trong Media3 khi có cả userAgent != null và key "User-Agent" trong defaultRequestProperties
        // sẽ gọi requestBuilder.addHeader("User-Agent", ...) khiến HTTP request bị gửi ĐÚP 2 lần User-Agent!
        // Cloudflare sẽ chặn ngay lập tức với lỗi HTTP 400 (Duplicate 'User-Agent' header found) hoặc trả về 404 HTML.
        val uaKeysToRemove = requestHeaders.keys.filter { it.equals("User-Agent", ignoreCase = true) }.toList()
        for (k in uaKeysToRemove) {
            requestHeaders.remove(k)
        }

        // Tự động suy diễn header Origin nếu có Referer mà chưa có Origin
        val referer = requestHeaders.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
        val hasOrigin = requestHeaders.keys.any { it.equals("Origin", ignoreCase = true) }
        if (!hasOrigin && !referer.isNullOrBlank()) {
            try {
                val refUri = Uri.parse(referer)
                val scheme = refUri.scheme ?: "https"
                val host = refUri.host
                if (!host.isNullOrBlank()) {
                    val portStr = if (refUri.port > 0 && refUri.port != 80 && refUri.port != 443) ":${refUri.port}" else ""
                    requestHeaders["Origin"] = "$scheme://$host$portStr"
                }
            } catch (_: Exception) {}
        }

        if (!requestHeaders.containsKey("Accept")) {
            requestHeaders["Accept"] = "*/*"
        }
        if (!requestHeaders.containsKey("Accept-Language")) {
            requestHeaders["Accept-Language"] = "vi,en-US;q=0.9,en;q=0.8"
        }

        val customVideoInterceptor = videoInterceptorProvider?.invoke(stream.url)
        val effectiveOkHttpClient = if (customVideoInterceptor != null) {
            android.util.Log.d("ExoPlayerManager", "Attaching custom video interceptor for ${stream.url.take(96)}")
            okHttpClient.newBuilder()
                .addInterceptor(customVideoInterceptor)
                .build()
        } else {
            okHttpClient
        }

        val httpDataSourceFactory = OkHttpDataSource.Factory(effectiveOkHttpClient).apply {
            setUserAgent(finalUserAgent)
            setDefaultRequestProperties(requestHeaders)
            setTransferListener(internalTransferListener)
        }

        val baseDataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
            .setTransferListener(internalTransferListener)

        val upstreamDataSourceFactory = com.jkhx.player.core.remote.datasource.RemoteDataSourceFactory(
            context = context,
            upstreamFactory = baseDataSourceFactory,
            transferListener = internalTransferListener
        )

        val isTorrentStream = stream.torrentInfoHash != null ||
            stream.stremioServerUrl != null ||
            stream.url.contains(":11470") ||
            stream.url.contains("/stream?link=", ignoreCase = true) ||
            stream.type.equals("torrent", ignoreCase = true)

        isTorrentCuesDisabled = isTorrentStream && !enableCuesSeek
        val matroskaFlags = if (isTorrentCuesDisabled) {
            MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES
        } else {
            0
        }

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMatroskaExtractorFlags(matroskaFlags)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS or
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
            )
            .setTsExtractorTimestampSearchBytes(1500 * 188)

        val uri = Uri.parse(stream.url)
        val mediaItemBuilder = MediaItem.Builder().setUri(uri)

        // Set mime type according to stream type
        val lowerType = stream.type.lowercase()
        val lowerUrl = stream.url.lowercase()
        val hasBase64M3u8 = stream.url.contains("wbGF5bGlzdC5tM3U4") ||
            stream.url.contains("cGxheWxpc3QubTN1OA") ||
            stream.url.contains("Lm0zdTg")
        val isHls = lowerType in listOf("m3u8", "hls") ||
            lowerUrl.contains(".m3u8") ||
            lowerUrl.contains("/hls") ||
            lowerUrl.contains("format=m3u8") ||
            lowerUrl.contains("type=m3u8") ||
            hasBase64M3u8
        val isDash = lowerType in listOf("dash", "mpd") || lowerUrl.contains(".mpd")

        when {
            isHls -> {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            isDash -> {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            }
            lowerType == "flv" || lowerUrl.contains(".flv") -> {
                mediaItemBuilder.setMimeType(MimeTypes.VIDEO_FLV)
            }
            // Không ép MIME type cho direct video (MKV/MP4/TS/AVI/WEBM).
            // Các Debrid (PikPak/AIOStreams) có thể đặt đuôi .mkv nhưng trả về stream MPEG-TS.
            // Để DefaultExtractorsFactory tự động sniff magic header (0x47, EBML, ftyp) để hỗ trợ seek chuẩn xác.
        }

        val mediaSourceFactory: MediaSource.Factory = DefaultMediaSourceFactory(context, extractorsFactory)
            .setDataSourceFactory(upstreamDataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(if (isTorrentStream) 8 else 3))

        currentMediaSourceFactory = mediaSourceFactory

        // Configure external subtitles (WebVTT, SRT)
        val subtitleConfigs = stream.subtitles.map { sub ->
            val isVietnamese = sub.language.equals("vi", ignoreCase = true) ||
                    sub.label.contains("việt", ignoreCase = true) ||
                    sub.label.contains("viet", ignoreCase = true)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setId(sub.url)
                .setMimeType(if (sub.format.contains("srt", ignoreCase = true)) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT)
                .setLanguage(sub.language.ifBlank { "vi" })
                .setLabel(sub.label)
                .setSelectionFlags(if (isVietnamese) (C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED) else C.SELECTION_FLAG_DEFAULT)
                .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                .build()
        }
        if (subtitleConfigs.isNotEmpty()) {
            mediaItemBuilder.setSubtitleConfigurations(subtitleConfigs)
            // Kích hoạt text track và ưu tiên tiếng Việt
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage("vi")
                .setSelectUndeterminedTextLanguage(true)
                .build()
        }

        val mediaSource = mediaSourceFactory.createMediaSource(mediaItemBuilder.build())
        // Luôn reset position về vị trí startPositionMs để tránh bị nhảy tiếp thời gian của tập trước
        player.setMediaSource(mediaSource, /* resetPosition = */ true)
        if (startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        player.play()
    }

    /**
     * Nạp phụ đề động từ file ngoài (tải online hoặc dịch AI) vào luồng phát hiện tại
     */
    fun addDynamicSubtitle(
        file: java.io.File,
        label: String,
        language: String = "vi",
        autoSelect: Boolean = true
    ) {
        val player = exoPlayer ?: return
        val stream = currentStream ?: return
        val factory = currentMediaSourceFactory ?: return

        val newSub = Subtitle(
            label = label,
            language = language,
            url = Uri.fromFile(file).toString(),
            format = if (file.name.endsWith(".vtt", ignoreCase = true)) "vtt" else "srt"
        )

        dynamicSubtitles.removeAll { it.url == newSub.url || it.label == newSub.label }
        dynamicSubtitles.add(newSub)

        val allSubs = stream.subtitles + dynamicSubtitles
        val subtitleConfigs = allSubs.map { sub ->
            val isVietnamese = sub.language.equals("vi", ignoreCase = true) ||
                    sub.label.contains("việt", ignoreCase = true) ||
                    sub.label.contains("viet", ignoreCase = true)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setId(sub.url)
                .setMimeType(if (sub.format.contains("srt", ignoreCase = true)) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT)
                .setLanguage(sub.language.ifBlank { "vi" })
                .setLabel(sub.label)
                .setSelectionFlags(if (isVietnamese) (C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED) else C.SELECTION_FLAG_DEFAULT)
                .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                .build()
        }

        val currentItem = player.currentMediaItem ?: return
        val updatedItem = currentItem.buildUpon()
            .setSubtitleConfigurations(subtitleConfigs)
            .build()

        val pos = player.currentPosition
        val isPlaying = player.playWhenReady
        val mediaSource = factory.createMediaSource(updatedItem)
        player.setMediaSource(mediaSource, /* resetPosition = */ false)
        player.seekTo(pos)
        player.playWhenReady = isPlaying

        if (autoSelect) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage(language)
                .build()
        }
    }

    fun getDynamicSubtitles(): List<Subtitle> = dynamicSubtitles.toList()

    fun setPlaybackSpeed(speed: Float) {
        activeMpvDelegate?.let {
            it.setPlaybackSpeed(speed)
            return
        }
        val currentPitch = exoPlayer?.playbackParameters?.pitch ?: 1.0f
        exoPlayer?.playbackParameters = PlaybackParameters(speed, currentPitch)
    }

    fun getVideoTracks(): List<VideoTrackOption> {
        val currentTracks = exoPlayer?.currentTracks ?: return emptyList()
        val list = mutableListOf<VideoTrackOption>()
        var gIdx = 0
        for (group in currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (tIdx in 0 until group.length) {
                    val format = group.getTrackFormat(tIdx)
                    val width = format.width
                    val height = format.height
                    val bitrate = format.bitrate
                    val label = when {
                        height > 0 -> "${height}p" + (if (bitrate > 0) " (${bitrate / 1000} kbps)" else "")
                        format.label != null -> format.label!!
                        else -> "Video Track ${tIdx + 1}"
                    }
                    val isSelected = group.isTrackSelected(tIdx)
                    list.add(
                        VideoTrackOption(
                            id = format.id ?: "$gIdx:$tIdx",
                            label = label,
                            width = width,
                            height = height,
                            bitrate = bitrate,
                            isSelected = isSelected,
                            groupIndex = gIdx,
                            trackIndex = tIdx
                        )
                    )
                }
            }
            gIdx++
        }
        return list
    }

    fun setVideoTrack(option: VideoTrackOption?) {
        val player = exoPlayer ?: return
        val currentTracks = player.currentTracks
        if (option == null) {
            // Auto: Xóa override chất lượng video
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
        } else {
            var gIdx = 0
            for (group in currentTracks.groups) {
                if (group.type == C.TRACK_TYPE_VIDEO && gIdx == option.groupIndex) {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
                        )
                        .build()
                    break
                }
                gIdx++
            }
        }
    }

    fun getSubtitleTracks(): List<SubtitleTrackOption> {
        val currentTracks = exoPlayer?.currentTracks ?: return emptyList()
        val list = mutableListOf<SubtitleTrackOption>()
        var gIdx = 0
        for (group in currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (tIdx in 0 until group.length) {
                    val format = group.getTrackFormat(tIdx)
                    // Bỏ qua các track rỗng không có label và không có language (triệt tiêu "Phụ đề 1")
                    if (format.label == null && format.language == null) {
                        continue
                    }

                    val lang = format.language
                    val label = format.label ?: if (!lang.isNullOrBlank()) {
                        when (lang.lowercase()) {
                            "vi", "vie", "vietnamese" -> "Tiếng Việt"
                            "en", "eng", "english" -> "Tiếng Anh"
                            "zh", "chi", "zho", "chinese" -> "Tiếng Trung"
                            "ko", "kor", "korean" -> "Tiếng Hàn"
                            "ja", "jpn", "japanese" -> "Tiếng Nhật"
                            "fr", "fra", "french" -> "Tiếng Pháp"
                            "es", "spa", "spanish" -> "Tiếng Tây Ban Nha"
                            "ru", "rus", "russian" -> "Tiếng Nga"
                            "th", "tha", "thai" -> "Tiếng Thái"
                            else -> lang.uppercase()
                        }
                    } else "Phụ đề ${tIdx + 1}"

                    val isSelected = group.isTrackSelected(tIdx)
                    list.add(
                        SubtitleTrackOption(
                            id = format.id ?: "$gIdx:$tIdx",
                            label = label,
                            language = format.language,
                            isSelected = isSelected,
                            groupIndex = gIdx,
                            trackIndex = tIdx
                        )
                    )
                }
            }
            gIdx++
        }
        return list
    }

    fun setSubtitleTrack(option: SubtitleTrackOption?) {
        activeMpvDelegate?.let { mpv ->
            if (option == null) {
                mpv.disableSubtitles()
            } else if (option.groupIndex >= 0) {
                mpv.selectSubtitleTrack(option.groupIndex)
            }
            return
        }
        val player = exoPlayer ?: return
        val currentTracks = player.currentTracks
        if (option == null) {
            // Tắt phụ đề
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setPreferredTextLanguage(null)
                .setPreferredTextRoleFlags(0)
                .build()
        } else {
            var gIdx = 0
            for (group in currentTracks.groups) {
                if (group.type == C.TRACK_TYPE_TEXT && gIdx == option.groupIndex) {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
                        )
                        .build()
                    break
                }
                gIdx++
            }
        }
    }

    fun selectDefaultSubtitleTrack() {
        val player = exoPlayer ?: return
        val currentTracks = player.currentTracks
        var gIdx = 0
        var foundOption: SubtitleTrackOption? = null
        for (group in currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (tIdx in 0 until group.length) {
                    val format = group.getTrackFormat(tIdx)
                    val label = format.label ?: format.language ?: "Phụ đề"
                    val lang = format.language ?: ""
                    val isVi = lang.equals("vi", ignoreCase = true) ||
                            label.contains("việt", ignoreCase = true) ||
                            label.contains("viet", ignoreCase = true)
                    val opt = SubtitleTrackOption(
                        id = format.id ?: "$gIdx:$tIdx",
                        label = label,
                        language = format.language,
                        isSelected = group.isTrackSelected(tIdx),
                        groupIndex = gIdx,
                        trackIndex = tIdx
                    )
                    if (isVi) {
                        foundOption = opt
                        break
                    }
                    if (foundOption == null) {
                        foundOption = opt
                    }
                }
            }
            if (foundOption != null && (foundOption.language == "vi" || foundOption.label.contains("việt", ignoreCase = true))) {
                break
            }
            gIdx++
        }
        if (foundOption != null) {
            setSubtitleTrack(foundOption)
        }
    }

    fun getAudioTracks(): List<AudioTrackOption> {
        val currentTracks = exoPlayer?.currentTracks ?: return emptyList()
        val list = mutableListOf<AudioTrackOption>()
        var gIdx = 0
        for (group in currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (tIdx in 0 until group.length) {
                    val format = group.getTrackFormat(tIdx)
                    val lang = format.language
                    val langName = if (!lang.isNullOrBlank()) {
                        when (lang.lowercase()) {
                            "vi", "vie", "vietnamese" -> "Tiếng Việt"
                            "en", "eng", "english" -> "Tiếng Anh"
                            "zh", "chi", "zho", "chinese" -> "Tiếng Trung"
                            "ko", "kor", "korean" -> "Tiếng Hàn"
                            "ja", "jpn", "japanese" -> "Tiếng Nhật"
                            "fr", "fra", "french" -> "Tiếng Pháp"
                            "es", "spa", "spanish" -> "Tiếng Tây Ban Nha"
                            "ru", "rus", "russian" -> "Tiếng Nga"
                            "th", "tha", "thai" -> "Tiếng Thái"
                            "de", "deu", "ger", "german" -> "Tiếng Đức"
                            "it", "ita", "italian" -> "Tiếng Ý"
                            "hi", "hin", "hindi" -> "Tiếng Hindi"
                            "id", "ind", "indonesian" -> "Tiếng Indo"
                            "pt", "por", "portuguese" -> "Tiếng Bồ Đào Nha"
                            else -> lang.uppercase()
                        }
                    } else null

                    val rawLabel = format.label
                    val primaryLabel = when {
                        !rawLabel.isNullOrBlank() -> rawLabel
                        !langName.isNullOrBlank() -> langName
                        else -> "Audio Track ${tIdx + 1}"
                    }

                    val isSelected = group.isTrackSelected(tIdx)
                    list.add(
                        AudioTrackOption(
                            id = format.id ?: "$gIdx:$tIdx",
                            label = primaryLabel,
                            language = format.language,
                            channelCount = format.channelCount,
                            sampleRate = format.sampleRate,
                            bitrate = format.bitrate,
                            mimeType = format.sampleMimeType,
                            roleFlags = format.roleFlags,
                            isSelected = isSelected,
                            groupIndex = gIdx,
                            trackIndex = tIdx
                        )
                    )
                }
            }
            gIdx++
        }
        return list
    }

    fun setAudioTrack(option: AudioTrackOption?) {
        activeMpvDelegate?.let { mpv ->
            if (option != null && option.groupIndex >= 0) {
                mpv.selectAudioTrack(option.groupIndex)
            }
            return
        }
        val player = exoPlayer ?: return
        val currentTracks = player.currentTracks
        if (option == null) {
            // Auto / Mặc định: Xóa override audio track
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .build()
        } else {
            var gIdx = 0
            for (group in currentTracks.groups) {
                if (group.type == C.TRACK_TYPE_AUDIO && gIdx == option.groupIndex) {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(
                            TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
                        )
                        .build()
                    break
                }
                gIdx++
            }
        }
    }

    fun formatAudioSpecs(option: AudioTrackOption): String {
        val parts = mutableListOf<String>()

        // 1. Kênh âm thanh (Channels)
        val channelStr = when (option.channelCount) {
            1 -> "Mono (1.0)"
            2 -> "Stereo (2.0)"
            6 -> "5.1 Surround"
            8 -> "7.1 Surround"
            in 3..5 -> "${option.channelCount} Channels"
            else -> if (option.channelCount > 8) "${option.channelCount} Channels" else ""
        }
        if (channelStr.isNotEmpty()) parts.add(channelStr)

        // 2. Chuẩn nén codec (Codec / Mime)
        val mime = option.mimeType?.lowercase() ?: ""
        val codecStr = when {
            mime.contains("ac3") || mime.contains("ac-3") -> "Dolby Digital"
            mime.contains("eac3") || mime.contains("e-ac-3") -> "Dolby Digital Plus"
            mime.contains("truehd") -> "Dolby TrueHD"
            mime.contains("dts-hd") -> "DTS-HD"
            mime.contains("dts") -> "DTS"
            mime.contains("opus") -> "Opus"
            mime.contains("flac") -> "FLAC"
            mime.contains("mp4a") || mime.contains("aac") -> "AAC"
            mime.contains("vorbis") -> "Vorbis"
            mime.contains("mp3") || mime.contains("mpeg") -> "MP3"
            else -> ""
        }
        if (codecStr.isNotEmpty()) parts.add(codecStr)

        // 3. Bitrate (nếu có)
        if (option.bitrate > 0) {
            parts.add("${option.bitrate / 1000} kbps")
        }

        // 4. Role flags (Lồng tiếng, Thuyết minh, v.v.)
        if (option.roleFlags and C.ROLE_FLAG_DUB != 0) {
            parts.add("Lồng tiếng")
        } else if (option.roleFlags and C.ROLE_FLAG_COMMENTARY != 0) {
            parts.add("Bình luận")
        }

        return parts.joinToString(" • ")
    }

    fun pause() {
        activeMpvDelegate?.let {
            it.setPaused(true)
            return
        }
        exoPlayer?.pause()
    }

    fun play() {
        activeMpvDelegate?.let {
            it.setPaused(false)
            return
        }
        exoPlayer?.play()
    }

    fun isMpvActive(): Boolean = activeMpvDelegate != null

    fun getCurrentPositionMs(): Long {
        activeMpvDelegate?.let { return it.currentPositionMs() }
        return exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
    }

    fun getDurationMs(): Long {
        activeMpvDelegate?.let { return it.durationMs() }
        return exoPlayer?.duration?.coerceAtLeast(0L) ?: 0L
    }

    fun isPlayingNow(): Boolean {
        activeMpvDelegate?.let { return it.isPlayingNow() }
        return exoPlayer?.isPlaying == true
    }

    fun getVolumeNormalized(): Float {
        activeMpvDelegate?.let { return it.getVolumeNormalized() }
        return exoPlayer?.volume ?: 1.0f
    }

    fun setVolumeNormalized(volume: Float) {
        val safeVol = volume.coerceIn(0f, 1f)
        activeMpvDelegate?.let {
            it.setVolumeNormalized(safeVol)
            return
        }
        exoPlayer?.volume = safeVol
    }

    fun setMpvSubtitleVisibility(visible: Boolean) {
        activeMpvDelegate?.setSubtitleVisibility(visible)
    }

    fun seekTo(positionMs: Long) {
        onSeekCallback?.invoke(positionMs.coerceAtLeast(0L))
        activeMpvDelegate?.let {
            it.seekToMs(positionMs)
            return
        }
        activeMpvDelegate?.let {
            it.seekToMs(positionMs)
            return
        }
        val p = exoPlayer ?: return
        val stream = currentStream
        if (isTorrentCuesDisabled && stream != null) {
            isTorrentCuesDisabled = false
            prepareStream(stream, startPositionMs = positionMs, enableCuesSeek = true, preserveDynamicSubtitles = true)
        } else {
            p.seekTo(positionMs)
        }
    }

    fun release() {
        activeMpvDelegate?.safeDestroy()
        activeMpvDelegate = null
        exoPlayer?.stop()
        exoPlayer?.release()
        exoPlayer = null
        trackSelector = null
    }
}

