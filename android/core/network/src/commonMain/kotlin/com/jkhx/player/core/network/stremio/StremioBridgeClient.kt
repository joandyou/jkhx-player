package com.jkhx.player.core.network.stremio

import com.jkhx.player.core.model.stremio.*
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.encodeUrlComponent
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

class StremioBridgeClient(
    private val client: HttpClient = createPlatformHttpClient(
        connectTimeoutMs = 20_000L,
        readTimeoutMs = 35_000L,
        useSmartProxyDns = false
    )
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    companion object {
        const val OFFICIAL_CINEMETA_URL = "https://v3-cinemeta.strem.io/manifest.json"

        fun buildTorrServerStreamUrl(rawServerUrl: String, infoHash: String, fileIndex1Based: Int): String {
            val baseUrl = rawServerUrl.trim().trimEnd('/')
            val cleanHash = infoHash.trim().lowercase()
            val magnet = encodeUrlComponent("magnet:?xt=urn:btih:$cleanHash")
            val safeIdx = fileIndex1Based.coerceAtLeast(1)
            return "$baseUrl/stream?link=$magnet&index=$safeIdx&play"
        }

        /**
         * Chuẩn hóa URL Stremio:
         * - Đổi stremio:// thành https://
         * - Tự động bổ sung https:// nếu thiếu scheme
         * - Tự động bổ sung /manifest.json nếu người dùng dán link domain gốc
         */
        fun normalizeManifestUrl(rawUrl: String): String {
            var url = rawUrl.trim()
            if (url.startsWith("stremio://", ignoreCase = true)) {
                url = "https://" + url.substring("stremio://".length)
            } else if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                url = "https://$url"
            }
            url = url.trimEnd('/')
            if (!url.endsWith("/manifest.json", ignoreCase = true) && !url.endsWith(".json", ignoreCase = true)) {
                url = "$url/manifest.json"
            }
            return url
        }

        fun extractBaseUrl(manifestUrl: String): String {
            val normalized = normalizeManifestUrl(manifestUrl)
            return if (normalized.endsWith("/manifest.json", ignoreCase = true)) {
                normalized.substring(0, normalized.length - "/manifest.json".length)
            } else {
                normalized.substringBeforeLast('/')
            }
        }
    }

    /**
     * Tải và phân tích manifest.json của Stremio Addon (trả về cả Manifest đã giải mã và chuỗi JSON nguyên bản)
     */
    suspend fun fetchManifestWithRaw(manifestUrl: String): Pair<StremioManifest, String> = withContext(Dispatchers.IO) {
        val targetUrl = normalizeManifestUrl(manifestUrl)
        val response = client.get(targetUrl) {
            header("User-Agent", "Stremio/4.4.168 (Android)")
            header("Accept", "application/json")
        }
        if (!response.status.isSuccess()) {
            throw Exception("HTTP ${response.status.value}: Không thể tải manifest từ $targetUrl")
        }
        val bodyStr = response.bodyAsText()
        if (bodyStr.isEmpty()) throw Exception("Empty manifest body")
        val manifest = json.decodeFromString<StremioManifest>(bodyStr)
        Pair(manifest, bodyStr)
    }

    suspend fun fetchManifest(manifestUrl: String): StremioManifest =
        fetchManifestWithRaw(manifestUrl).first

    suspend fun fetchCatalog(
        manifestUrl: String,
        type: String,
        id: String,
        skip: Int = 0,
        genre: String? = null,
        search: String? = null
    ): List<StremioMetaPreview> = withContext(Dispatchers.IO) {
        val baseUrl = extractBaseUrl(manifestUrl)

        val extraParts = mutableListOf<String>()
        if (!search.isNullOrBlank()) {
            extraParts.add("search=${encodeUrlComponent(search.trim())}")
        }
        if (!genre.isNullOrBlank()) {
            extraParts.add("genre=${encodeUrlComponent(genre.trim())}")
        }
        if (skip > 0) {
            extraParts.add("skip=$skip")
        }

        val endpointUrl = if (extraParts.isNotEmpty()) {
            val extraString = extraParts.joinToString("&")
            "$baseUrl/catalog/$type/$id/$extraString.json"
        } else {
            "$baseUrl/catalog/$type/$id.json"
        }

        try {
            val response = client.get(endpointUrl) {
                header("User-Agent", "Stremio/4.4.168 (Android)")
                header("Accept", "application/json")
            }
            if (!response.status.isSuccess()) return@withContext emptyList()
            val body = response.bodyAsText()
            if (body.isEmpty()) return@withContext emptyList()
            val parsed = json.decodeFromString<StremioCatalogResponse>(body)
            parsed.metas
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchMeta(
        manifestUrl: String,
        type: String,
        id: String
    ): StremioMetaDetail? = withContext(Dispatchers.IO) {
        val baseUrl = extractBaseUrl(manifestUrl)
        val encodedId = encodeUrlComponent(id).replace("+", "%20")
        val endpointUrl = "$baseUrl/meta/$type/$encodedId.json"

        var meta = fetchMetaFromUrl(endpointUrl)
        val imdbMatch = Regex("""(tt\d+)""", RegexOption.IGNORE_CASE).find(id)?.groupValues?.get(1)
        if (meta == null && !imdbMatch.isNullOrBlank() && !manifestUrl.contains("cinemeta")) {
            val cinemetaBase = extractBaseUrl(OFFICIAL_CINEMETA_URL)
            val cinemetaType = if (type.equals("series", ignoreCase = true) || type.equals("tv", ignoreCase = true)) "series" else "movie"
            meta = fetchMetaFromUrl("$cinemetaBase/meta/$cinemetaType/$imdbMatch.json")
            if (meta == null) {
                val altType = if (cinemetaType == "movie") "series" else "movie"
                meta = fetchMetaFromUrl("$cinemetaBase/meta/$altType/$imdbMatch.json")
            }
        }
        meta
    }

    private suspend fun fetchMetaFromUrl(url: String): StremioMetaDetail? {
        return try {
            val response = client.get(url) {
                header("User-Agent", "Stremio/4.4.168 (Android)")
                header("Accept", "application/json")
            }
            if (!response.status.isSuccess()) return null
            val body = response.bodyAsText()
            if (body.isEmpty()) return null
            val parsed = json.decodeFromString<StremioMetaResponse>(body)
            parsed.meta
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchStreams(
        manifestUrl: String,
        type: String,
        videoId: String
    ): List<StremioStream> = withContext(Dispatchers.IO) {
        val baseUrl = extractBaseUrl(manifestUrl)
        val encodedVideoId = encodeUrlComponent(videoId).replace("+", "%20")
        val endpointUrl = "$baseUrl/stream/$type/$encodedVideoId.json"

        try {
            val response = client.get(endpointUrl) {
                header("User-Agent", "Stremio/4.4.168 (Android)")
                header("Accept", "application/json")
            }
            if (!response.status.isSuccess()) return@withContext emptyList()
            val body = response.bodyAsText()
            if (body.isEmpty()) return@withContext emptyList()
            val parsed = json.decodeFromString<StremioStreamResponse>(body)
            parsed.streams
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchSubtitles(
        manifestUrl: String,
        type: String,
        videoId: String
    ): List<StremioStreamSubtitle> = withContext(Dispatchers.IO) {
        val baseUrl = extractBaseUrl(manifestUrl)
        val encodedVideoId = encodeUrlComponent(videoId).replace("+", "%20")
        val endpointUrl = "$baseUrl/subtitles/$type/$encodedVideoId.json"

        try {
            val response = client.get(endpointUrl) {
                header("User-Agent", "Stremio/4.4.168 (Android)")
                header("Accept", "application/json")
            }
            if (!response.status.isSuccess()) return@withContext emptyList()
            val body = response.bodyAsText()
            if (body.isEmpty()) return@withContext emptyList()
            val parsed = json.decodeFromString<StremioSubtitleResponse>(body)
            parsed.subtitles.filter { it.url.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun checkHealth(manifestUrl: String): Pair<Boolean, Long> = withContext(Dispatchers.IO) {
        val start = currentTimeMillis()
        try {
            fetchManifest(manifestUrl)
            val latency = currentTimeMillis() - start
            Pair(true, latency)
        } catch (_: Exception) {
            val latency = currentTimeMillis() - start
            Pair(false, latency)
        }
    }

    fun normalizeServerUrl(rawUrl: String): String {
        var url = rawUrl.trim().filter { !it.isWhitespace() }
        url = when {
            url.startsWith("https://", ignoreCase = true) -> "https://" + url.substring(8)
            url.startsWith("http://", ignoreCase = true) -> "http://" + url.substring(7)
            else -> {
                val hostPart = url.substringBefore('/')
                val isLocalOrIp = hostPart.startsWith("localhost", ignoreCase = true) ||
                    hostPart.startsWith("127.") ||
                    hostPart.startsWith("192.168.") ||
                    hostPart.startsWith("10.") ||
                    hostPart.contains(':')
                if (isLocalOrIp) "http://$url" else "https://$url"
            }
        }
        return url.trimEnd('/')
    }

    suspend fun checkStreamingServerHealth(rawServerUrl: String): StremioServerHealth = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val start = currentTimeMillis()

        try {
            val response = withTimeout(8_000L) {
                client.get("$baseUrl/settings") {
                    header("User-Agent", "Stremio/4.4.168 (Android)")
                    header("Accept", "application/json")
                }
            }
            val latency = currentTimeMillis() - start
            if (response.status.isSuccess()) {
                val bodyStr = response.bodyAsText()
                val settings = try {
                    json.decodeFromString<StremioServerSettings>(bodyStr)
                } catch (_: Exception) { null }

                StremioServerHealth(
                    isOnline = true,
                    latencyMs = latency,
                    version = settings?.values?.serverVersion ?: "v0.1.8",
                    cacheSizeFormatted = settings?.values?.cacheSizeFormatted,
                    rawCacheSize = settings?.values?.cacheSize?.toLong(),
                    btProfile = settings?.values?.btProfile,
                    maxConnections = settings?.values?.btMaxConnections
                )
            } else {
                val statsResp = withTimeout(8_000L) {
                    client.get("$baseUrl/stats.json") {
                        header("User-Agent", "Stremio/4.4.168 (Android)")
                    }
                }
                if (statsResp.status.isSuccess()) {
                    StremioServerHealth(
                        isOnline = true,
                        latencyMs = currentTimeMillis() - start,
                        version = "v0.1.8"
                    )
                } else {
                    StremioServerHealth(isOnline = false, version = "HTTP ${statsResp.status.value}")
                }
            }
        } catch (e: Exception) {
            StremioServerHealth(isOnline = false, version = e.message?.take(60))
        }
    }

    suspend fun fetchTorrentStats(rawServerUrl: String, infoHash: String): StremioTorrentStats? = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val cleanHash = infoHash.trim().lowercase()
        val endpoint = "$baseUrl/$cleanHash/stats.json"

        try {
            val response = withTimeout(8_000L) {
                client.get(endpoint) {
                    header("User-Agent", "Stremio/4.4.168 (Android)")
                    header("Accept", "application/json")
                }
            }
            if (!response.status.isSuccess()) return@withContext null
            val body = response.bodyAsText()
            if (body.isEmpty()) return@withContext null
            json.decodeFromString<StremioTorrentStats>(body)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun updateStreamingServerSettings(rawServerUrl: String, jsonBody: String): Boolean = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val endpoint = "$baseUrl/settings"
        try {
            val response = client.post(endpoint) {
                header("User-Agent", "Stremio/4.4.168 (Android)")
                contentType(ContentType.Application.Json)
                setBody(jsonBody)
            }
            response.status.isSuccess()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun resolveTorrentFileIdx(
        rawServerUrl: String,
        infoHash: String,
        preferredFileIdx: Int? = null
    ): Int = withContext(Dispatchers.IO) {
        if (preferredFileIdx != null && preferredFileIdx >= 0) {
            return@withContext preferredFileIdx
        }
        var attempts = 0
        while (attempts < 5) {
            val stats = fetchTorrentStats(rawServerUrl, infoHash)
            if (stats != null && stats.files.isNotEmpty()) {
                val sName = stats.streamName
                if (!sName.isNullOrBlank()) {
                    val streamBaseName = sName.substringAfterLast('/')
                    val matchedIdx = stats.files.indexOfFirst {
                        it.name.equals(sName, ignoreCase = true) ||
                            it.name.substringAfterLast('/').equals(streamBaseName, ignoreCase = true) ||
                            it.path?.equals(sName, ignoreCase = true) == true
                    }
                    if (matchedIdx >= 0) return@withContext matchedIdx
                }

                val videoExtensions = listOf(".mp4", ".mkv", ".avi", ".webm", ".ts", ".mov", ".m4v", ".flv")
                val videoFilesWithIndex = stats.files.mapIndexed { idx, f -> idx to f }
                    .filter { (_, f) -> videoExtensions.any { ext -> f.name.endsWith(ext, ignoreCase = true) } }

                if (videoFilesWithIndex.isNotEmpty()) {
                    val best = videoFilesWithIndex.maxByOrNull { it.second.length }
                    if (best != null && best.second.length > 5L * 1024L * 1024L) {
                        return@withContext best.first
                    }
                }

                val largest = stats.files.mapIndexed { idx, f -> idx to f }.maxByOrNull { it.second.length }
                if (largest != null && largest.second.length > 20L * 1024L * 1024L) {
                    return@withContext largest.first
                }
            }
            attempts++
            delay(500)
        }
        0
    }

    suspend fun checkTorrServerHealth(rawServerUrl: String, authHeader: String?): StremioServerHealth = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        try {
            val start = currentTimeMillis()
            val resp = withTimeout(8_000L) {
                client.get("$baseUrl/echo") {
                    header("Accept", "*/*")
                    header("User-Agent", "Mozilla/5.0")
                    if (!authHeader.isNullOrBlank()) {
                        header("Authorization", authHeader)
                    }
                }
            }
            val latency = currentTimeMillis() - start
            if (resp.status.value == 401 || resp.status.value == 403) {
                return@withContext StremioServerHealth(isOnline = false, latencyMs = latency, version = "Auth 401")
            }

            val echoVersion = if (resp.status.isSuccess()) {
                resp.bodyAsText().trim().take(32).ifBlank { "TorrServer" }
            } else {
                null
            }

            // TorrServer /echo luôn công khai kể cả khi bật --httpauth/accs.db,
            // nên cần kiểm tra thêm endpoint có bảo vệ xác thực (/torrents hoặc /settings).
            val authResp = withTimeout(8_000L) {
                client.post("$baseUrl/torrents") {
                    header("Accept", "application/json")
                    header("User-Agent", "Mozilla/5.0")
                    if (!authHeader.isNullOrBlank()) {
                        header("Authorization", authHeader)
                    }
                    contentType(ContentType.Application.Json)
                    setBody("""{"action":"list"}""")
                }
            }
            val totalLatency = currentTimeMillis() - start
            if (authResp.status.value == 401 || authResp.status.value == 403) {
                return@withContext StremioServerHealth(isOnline = false, latencyMs = totalLatency, version = "Auth 401")
            }
            if (authResp.status.isSuccess()) {
                return@withContext StremioServerHealth(
                    isOnline = true,
                    latencyMs = totalLatency,
                    version = echoVersion ?: "TorrServer"
                )
            }

            val settingsResp = withTimeout(8_000L) {
                client.post("$baseUrl/settings") {
                    header("Accept", "application/json")
                    header("User-Agent", "Mozilla/5.0")
                    if (!authHeader.isNullOrBlank()) {
                        header("Authorization", authHeader)
                    }
                    contentType(ContentType.Application.Json)
                    setBody("""{"action":"get"}""")
                }
            }
            val finalLatency = currentTimeMillis() - start
            if (settingsResp.status.value == 401 || settingsResp.status.value == 403) {
                StremioServerHealth(isOnline = false, latencyMs = finalLatency, version = "Auth 401")
            } else if (settingsResp.status.isSuccess()) {
                StremioServerHealth(
                    isOnline = true,
                    latencyMs = finalLatency,
                    version = echoVersion ?: "TorrServer"
                )
            } else if (echoVersion != null && authResp.status.value !in listOf(401, 403)) {
                val errCode = authResp.status.value
                StremioServerHealth(isOnline = false, version = "HTTP $errCode")
            } else {
                val bodyErr = runCatching { resp.bodyAsText().trim().take(40) }.getOrNull().orEmpty()
                val detail = if (bodyErr.isNotBlank()) "HTTP ${resp.status.value}: $bodyErr" else "HTTP ${resp.status.value}"
                StremioServerHealth(isOnline = false, version = detail)
            }
        } catch (e: Exception) {
            StremioServerHealth(isOnline = false, version = e.message?.take(60))
        }
    }

    suspend fun fetchTorrServerStats(
        rawServerUrl: String,
        authHeader: String?,
        infoHash: String
    ): StremioTorrentStats? = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val cleanHash = infoHash.trim().lowercase()
        val payload = """{"action":"get","hash":"$cleanHash"}"""

        try {
            val resp = withTimeout(8_000L) {
                client.post("$baseUrl/torrents") {
                    header("Accept", "application/json")
                    if (!authHeader.isNullOrBlank()) {
                        header("Authorization", authHeader)
                    }
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
            }
            if (!resp.status.isSuccess()) return@withContext null
            val text = resp.bodyAsText()
            if (text.isEmpty()) return@withContext null
            val obj = json.parseToJsonElement(text).jsonObject
            val torrentSize = obj["torrent_size"]?.jsonPrimitive?.longOrNull ?: 0L
            val loadedSize = obj["loaded_size"]?.jsonPrimitive?.longOrNull
                ?: obj["bytes_read"]?.jsonPrimitive?.longOrNull
                ?: 0L
            val progress = if (torrentSize > 0L) (loadedSize.toDouble() / torrentSize.toDouble()).coerceIn(0.0, 1.0) else 0.0

            val fileStatsArr = obj["file_stats"]?.jsonArray
            val files = mutableListOf<StremioTorrentFile>()
            if (fileStatsArr != null) {
                for (el in fileStatsArr) {
                    val fObj = el.jsonObject
                    val path = fObj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    files.add(
                        StremioTorrentFile(
                            name = path.substringAfterLast('/'),
                            length = fObj["length"]?.jsonPrimitive?.longOrNull ?: 0L,
                            path = path
                        )
                    )
                }
            }

            val titleVal = obj["title"]?.jsonPrimitive?.contentOrNull
                ?: obj["name"]?.jsonPrimitive?.contentOrNull

            StremioTorrentStats(
                infoHash = obj["hash"]?.jsonPrimitive?.contentOrNull ?: cleanHash,
                name = titleVal?.ifBlank { null },
                peers = obj["active_peers"]?.jsonPrimitive?.intOrNull ?: 0,
                downloadSpeed = obj["download_speed"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                uploadSpeed = obj["upload_speed"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                downloaded = loadedSize,
                streamProgress = progress,
                streamLen = torrentSize,
                swarmConnections = obj["connected_seeders"]?.jsonPrimitive?.intOrNull ?: 0,
                swarmSize = obj["total_peers"]?.jsonPrimitive?.intOrNull ?: 0,
                files = files
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveTorrServerFileIndex(
        rawServerUrl: String,
        authHeader: String?,
        infoHash: String,
        preferredFileIdx: Int? = null
    ): Int = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(rawServerUrl)
        val cleanHash = infoHash.trim().lowercase()
        val payload = """{"action":"add","link":"magnet:?xt=urn:btih:$cleanHash","save_to_db":false}"""

        try {
            val resp = client.post("$baseUrl/torrents") {
                header("Accept", "application/json")
                if (!authHeader.isNullOrBlank()) {
                    header("Authorization", authHeader)
                }
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
            if (preferredFileIdx != null && preferredFileIdx >= 0) {
                return@withContext preferredFileIdx + 1
            }
            if (resp.status.isSuccess()) {
                val text = resp.bodyAsText()
                if (text.isNotBlank()) {
                    val obj = json.parseToJsonElement(text).jsonObject
                    val fileStatsArr = obj["file_stats"]?.jsonArray
                    if (fileStatsArr != null && fileStatsArr.isNotEmpty()) {
                        val videoExts = listOf(".mp4", ".mkv", ".avi", ".webm", ".ts", ".mov", ".m4v", ".flv")
                        var bestVideoId = -1
                        var bestVideoLen = -1L
                        var largestId = 1
                        var largestLen = -1L
                        fileStatsArr.forEachIndexed { idx, el ->
                            val fObj = el.jsonObject
                            val id = fObj["id"]?.jsonPrimitive?.intOrNull ?: (idx + 1)
                            val path = fObj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val len = fObj["length"]?.jsonPrimitive?.longOrNull ?: 0L
                            if (len > largestLen) {
                                largestLen = len
                                largestId = id
                            }
                            if (videoExts.any { path.endsWith(it, ignoreCase = true) } && len > bestVideoLen) {
                                bestVideoLen = len
                                bestVideoId = id
                            }
                        }
                        if (bestVideoId > 0) return@withContext bestVideoId
                        if (largestId > 0) return@withContext largestId
                    }
                }
            }
        } catch (_: Exception) {
        }
        1
    }
}
