package com.jkhx.player.shared.subtitle

import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.network.encodeUrlComponent
import com.jkhx.player.plugin.manager.PluginFileStore
import com.jkhx.player.plugin.manager.PluginManager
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class SharedSubtitleService(
    private val httpClient: HttpClient,
    private val pluginManager: PluginManager
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun searchSubtitles(
        detail: MovieDetail,
        episode: EpisodeData,
        openSubtitlesApiKey: String,
        subdlApiKey: String,
        customQuery: String? = null
    ): List<RemoteSubtitleItem> = withContext(Dispatchers.IO) {
        coroutineScope {
            val stremioTask = async { searchStremioSubtitles(detail, episode) }
            val osTask = async {
                if (openSubtitlesApiKey.isNotBlank()) searchOpenSubtitles(detail, episode, openSubtitlesApiKey.trim(), customQuery)
                else emptyList()
            }
            val subdlTask = async {
                if (subdlApiKey.isNotBlank()) searchSubdl(detail, episode, subdlApiKey.trim(), customQuery)
                else emptyList()
            }
            (stremioTask.await() + osTask.await() + subdlTask.await())
        }
    }

    private suspend fun searchStremioSubtitles(
        detail: MovieDetail,
        episode: EpisodeData
    ): List<RemoteSubtitleItem> {
        val addons = pluginManager.getActiveSubtitleAddons()
        if (addons.isEmpty()) return emptyList()
        val baseId = detail.imdbId?.takeIf { it.isNotBlank() }
            ?: detail.slug.takeIf { it.startsWith("tt") }
            ?: return emptyList()
        val isSeries = detail.episodes.sumOf { it.episodes.size } > 1 ||
            detail.type.equals("series", ignoreCase = true)
        val stremioType = if (isSeries) "series" else "movie"
        val videoId = if (isSeries) {
            val s = episode.season ?: 1
            val e = episode.number ?: 1
            "$baseId:$s:$e"
        } else {
            baseId
        }
        return coroutineScope {
            addons.map { (manifestUrl, manifest) ->
                async {
                    runCatching {
                        pluginManager.getStremioClient()
                            .fetchSubtitles(manifestUrl, stremioType, videoId)
                            .mapIndexed { idx, sub ->
                                RemoteSubtitleItem(
                                    id = "stremio_sub_${manifest.id}_$idx",
                                    providerName = manifest.name,
                                    title = "${manifest.name} (${sub.lang})",
                                    language = sub.lang,
                                    url = sub.url
                                )
                            }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    private suspend fun searchOpenSubtitles(
        detail: MovieDetail,
        episode: EpisodeData,
        apiKey: String,
        customQuery: String? = null
    ): List<RemoteSubtitleItem> = runCatching {
        val rawQuery = customQuery?.trim()?.takeIf { it.isNotBlank() }
            ?: detail.originName?.takeIf { it.isNotBlank() }
            ?: detail.name
        val query = encodeUrlComponent(rawQuery)
        val imdbParam = if (customQuery.isNullOrBlank()) {
            detail.imdbId?.removePrefix("tt")?.takeIf { it.isNotBlank() }?.let { "&imdb_id=$it" }.orEmpty()
        } else ""
        val url = "https://api.opensubtitles.com/api/v1/subtitles?query=$query$imdbParam&languages=vi,en"
        val resp = httpClient.get(url) {
            header("Api-Key", apiKey)
            header("User-Agent", "JKHXPlayer v2.0")
            header("Accept", "application/json")
        }
        if (!resp.status.isSuccess()) return emptyList()
        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        val dataArr = root["data"]?.jsonArray ?: return emptyList()
        dataArr.mapIndexedNotNull { idx, elem ->
            val obj = elem.jsonObject
            val attrs = obj["attributes"]?.jsonObject ?: return@mapIndexedNotNull null
            val lang = attrs["language"]?.jsonPrimitive?.contentOrNull ?: "en"
            val release = attrs["release"]?.jsonPrimitive?.contentOrNull ?: detail.name
            val files = attrs["files"]?.jsonArray ?: return@mapIndexedNotNull null
            val fileId = files.firstOrNull()?.jsonObject?.get("file_id")?.jsonPrimitive?.intOrNull
                ?: return@mapIndexedNotNull null
            RemoteSubtitleItem(
                id = "os_${fileId}_$idx",
                providerName = "OpenSubtitles",
                title = release,
                language = lang,
                url = "",
                downloadFileId = fileId
            )
        }
    }.getOrDefault(emptyList())

    private suspend fun searchSubdl(
        detail: MovieDetail,
        episode: EpisodeData,
        apiKey: String,
        customQuery: String? = null
    ): List<RemoteSubtitleItem> = runCatching {
        val rawQuery = customQuery?.trim()?.takeIf { it.isNotBlank() }
            ?: detail.originName?.takeIf { it.isNotBlank() }
            ?: detail.name
        val query = encodeUrlComponent(rawQuery)
        val imdbParam = if (customQuery.isNullOrBlank()) {
            detail.imdbId?.takeIf { it.isNotBlank() }?.let { "&imdb_id=$it" }.orEmpty()
        } else ""
        val url = "https://api.subdl.com/api/v1/subtitles?api_key=${encodeUrlComponent(apiKey)}&film_name=$query$imdbParam&languages=VI,EN"
        val resp = httpClient.get(url) {
            header("Accept", "application/json")
        }
        if (!resp.status.isSuccess()) return emptyList()
        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        val subs = root["subtitles"]?.jsonArray ?: return emptyList()
        subs.mapIndexedNotNull { idx, elem ->
            val obj = elem.jsonObject
            val subUrl = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
            val fullUrl = if (subUrl.startsWith("http")) subUrl else "https://dl.subdl.com$subUrl"
            val release = obj["release_name"]?.jsonPrimitive?.contentOrNull
                ?: obj["name"]?.jsonPrimitive?.contentOrNull
                ?: detail.name
            val lang = obj["lang"]?.jsonPrimitive?.contentOrNull ?: "en"
            RemoteSubtitleItem(
                id = "subdl_$idx",
                providerName = "Subdl",
                title = release,
                language = lang,
                url = fullUrl
            )
        }
    }.getOrDefault(emptyList())

    suspend fun downloadSubtitleText(
        item: RemoteSubtitleItem,
        openSubtitlesApiKey: String
    ): String = withContext(Dispatchers.IO) {
        val targetUrl = if (item.downloadFileId != null) {
            val bodyJson = buildJsonObject {
                put("file_id", item.downloadFileId)
            }.toString()
            val dlResp = httpClient.post("https://api.opensubtitles.com/api/v1/download") {
                header("Api-Key", openSubtitlesApiKey.trim())
                header("User-Agent", "JKHXPlayer v2.0")
                contentType(ContentType.Application.Json)
                setBody(bodyJson)
            }
            if (!dlResp.status.isSuccess()) {
                error("OpenSubtitles download HTTP ${dlResp.status.value}")
            }
            val parsed = json.parseToJsonElement(dlResp.bodyAsText()).jsonObject
            parsed["link"]?.jsonPrimitive?.contentOrNull
                ?: error("Missing OpenSubtitles download link")
        } else {
            item.url
        }

        val resp = httpClient.get(targetUrl)
        if (!resp.status.isSuccess()) {
            error("Subtitle fetch HTTP ${resp.status.value}")
        }
        resp.bodyAsText()
    }

    fun saveSubtitleToCache(fileName: String, srtContent: String): String {
        val dir = PluginFileStore.joinPath(PluginFileStore.defaultPluginsDirPath(), "subtitles_cache")
        PluginFileStore.ensureDir(dir)
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val path = PluginFileStore.joinPath(dir, safeName)
        PluginFileStore.writeText(path, srtContent)
        return path
    }

    suspend fun translateCuesWithGemini(
        cues: List<SubtitleCue>,
        targetLanguageName: String,
        apiKey: String,
        model: String,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotBlank()) { "Gemini API Key is empty" }
        val cleanModel = model.trim().ifBlank { "gemini-2.0-flash" }
        val batchSize = 40
        val out = cues.toMutableList()
        var done = 0
        onProgress(0, cues.size)

        for (start in cues.indices step batchSize) {
            val end = minOf(start + batchSize, cues.size)
            val batch = cues.subList(start, end)
            val numberedInput = batch.mapIndexed { localIdx, cue ->
                "[$localIdx] ${cue.text.replace('\n', ' ')}"
            }.joinToString("\n")

            val prompt = buildString {
                appendLine("Translate the following subtitle lines into $targetLanguageName naturally for movie dialogue.")
                appendLine("Keep the exact [index] prefix on every line and return ONLY the translated lines.")
                appendLine()
                append(numberedInput)
            }

            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", prompt) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.2)
                })
            }.toString()

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=${encodeUrlComponent(cleanKey)}"
            val resp = httpClient.post(url) {
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
            if (!resp.status.isSuccess()) {
                error("Gemini HTTP ${resp.status.value}: ${resp.bodyAsText().take(200)}")
            }
            val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
            val replyText = root["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                .orEmpty()

            val lineRegex = Regex("""^\[(\d+)]\s*(.+)$""")
            val mapped = mutableMapOf<Int, String>()
            replyText.lines().forEach { line ->
                val m = lineRegex.find(line.trim())
                if (m != null) {
                    val idx = m.groupValues[1].toIntOrNull()
                    val txt = m.groupValues[2].trim()
                    if (idx != null && txt.isNotEmpty()) mapped[idx] = txt
                }
            }

            for (localIdx in batch.indices) {
                val translated = mapped[localIdx]
                if (!translated.isNullOrBlank()) {
                    out[start + localIdx] = batch[localIdx].copy(text = translated)
                }
            }
            done = end
            onProgress(done, cues.size)
        }
        out
    }

    suspend fun testGeminiConnection(apiKey: String, model: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext false to "API Key is empty"
        val cleanModel = model.trim().ifBlank { "gemini-2.0-flash" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=${encodeUrlComponent(cleanKey)}"
        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", "Reply with exactly one word: OK") })
                    })
                })
            })
        }.toString()

        return@withContext try {
            val resp = httpClient.post(url) {
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
            if (resp.status.isSuccess()) {
                true to "Gemini ($cleanModel) OK"
            } else {
                false to "HTTP ${resp.status.value}"
            }
        } catch (e: Exception) {
            false to (e.message ?: "Connection failed")
        }
    }
}
