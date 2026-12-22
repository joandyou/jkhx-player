package com.jkhx.player.plugin.cloudstream

import com.jkhx.player.core.model.CastMember
import android.util.Log
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.model.HomeResult
import com.jkhx.player.core.model.HomeSection
import com.jkhx.player.core.model.MenuItem
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.model.PluginHealthStatus
import com.jkhx.player.core.model.SearchResult
import com.jkhx.player.core.model.Subtitle
import com.jkhx.player.plugin.api.LoadedPlugin
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.ShowStatus
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import java.net.URI

/**
 * Lưu ánh xạ URL -> OkHttp Interceptor do MainAPI.getVideoInterceptor(link) của plugin .cs3 trả về
 * (ví dụ: hydrax-relay.internal trong CLBPhimXua), giới hạn 64 mục gần nhất tránh rò rỉ bộ nhớ.
 */
object CloudStreamVideoInterceptorRegistry {
    private const val MAX_ENTRIES = 64
    private val byUrl = object : LinkedHashMap<String, Interceptor>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Interceptor>?): Boolean =
            size > MAX_ENTRIES
    }
    private val byInternalHost = LinkedHashMap<String, Interceptor>()

    @Synchronized
    fun register(url: String, interceptor: Interceptor) {
        if (url.isBlank()) return
        byUrl[url] = interceptor
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull()
        if (!host.isNullOrBlank() && (host.endsWith(".internal") || host == "localhost" || host == "127.0.0.1")) {
            byInternalHost[host] = interceptor
        }
    }

    @Synchronized
    fun find(url: String): Interceptor? {
        byUrl[url]?.let { return it }
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull()
        if (!host.isNullOrBlank()) {
            byInternalHost[host]?.let { return it }
        }
        return null
    }
}

class CloudStreamPluginWrapper(
    val api: MainAPI,
    private val pluginKey: String,
    override val version: String
) : LoadedPlugin {

    companion object {
        private const val TAG = "CloudStreamWrapper"
        const val DEFAULT_ANDROID_UA =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

        fun makePluginId(internalName: String): String {
            val safe = internalName.lowercase().replace(Regex("[^a-z0-9_-]"), "_")
            return "cs3_$safe"
        }
    }

    override val id: String = makePluginId(pluginKey)
    override val name: String = api.name.ifBlank { pluginKey }

    private fun SearchResponse.toMovieItem(): MovieItem {
        val itemType = when (type) {
            TvType.Movie -> "single"
            TvType.Anime, TvType.AnimeMovie, TvType.OVA -> "hoathinh"
            else -> "series"
        }
        val epText = (this as? AnimeSearchResponse)?.episodes?.let { map ->
            map[DubStatus.Subbed] ?: map[DubStatus.Dubbed] ?: map.values.firstOrNull()
        }?.let { "Tập $it" }

        return MovieItem(
            slug = url,
            name = name,
            originName = name,
            thumbUrl = posterUrl,
            posterUrl = posterUrl,
            type = itemType,
            providerId = this@CloudStreamPluginWrapper.id,
            episodeCurrent = epText,
            rating = score?.toDouble(10)
        )
    }

    override suspend fun getHome(): HomeResult = withContext(Dispatchers.IO) {
        val pages = api.mainPage
        if (pages.isEmpty()) {
            Log.w(TAG, "getHome(${api.name}): mainPage is empty")
            return@withContext HomeResult()
        }

        val lastError = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val sections = coroutineScope {
            pages.map { page ->
                async {
                    try {
                        val resp = kotlinx.coroutines.withTimeout(15_000L) {
                            api.getMainPage(
                                1,
                                MainPageRequest(page.name, page.data, page.horizontalImages)
                            )
                        }
                        val mapped = resp?.items?.map { homeList ->
                            HomeSection(
                                title = homeList.name,
                                items = homeList.list.map { it.toMovieItem() },
                                type = page.name,
                                slug = page.data
                            )
                        } ?: emptyList()
                        val itemCount = mapped.sumOf { it.items.size }
                        if (itemCount == 0) {
                            Log.w(TAG, "getHome(${api.name}) [${page.name}]: 0 items (data=${page.data})")
                        } else {
                            Log.d(TAG, "getHome(${api.name}) [${page.name}]: $itemCount items")
                        }
                        mapped
                    } catch (ce: kotlinx.coroutines.TimeoutCancellationException) {
                        Log.e(TAG, "getHome(${api.name}) [${page.name}] timeout after 15s (data=${page.data})")
                        lastError.compareAndSet(null, Exception("Timeout 15s khi tải ${page.name}", ce))
                        emptyList()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.e(TAG, "getHome(${api.name}) [${page.name}] error: ${t::class.java.simpleName}: ${t.message}", t)
                        lastError.compareAndSet(null, t)
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }

        if (sections.isEmpty()) {
            lastError.get()?.let { err ->
                throw Exception(err.message ?: err.javaClass.simpleName, err)
            }
        }

        HomeResult(sections = sections)
    }

    override suspend fun getMenu(forceRefresh: Boolean): List<MenuItem> {
        return api.mainPage.map { page ->
            MenuItem(
                title = page.name,
                type = page.name,
                slug = page.data
            )
        }
    }

    override suspend fun getList(
        type: String?,
        slug: String?,
        page: Int,
        filters: Map<String, String>?
    ): SearchResult = withContext(Dispatchers.IO) {
        try {
            val targetData = slug ?: api.mainPage.firstOrNull()?.data ?: return@withContext SearchResult()
            val targetName = type ?: api.mainPage.firstOrNull()?.name ?: ""
            val resp = api.getMainPage(page, MainPageRequest(targetName, targetData, false))
            val items = resp?.items?.flatMap { it.list }?.map { it.toMovieItem() } ?: emptyList()
            SearchResult(
                items = items,
                page = page,
                hasNext = resp?.hasNext == true && items.isNotEmpty()
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw Exception(t.message ?: t.javaClass.simpleName, t)
        }
    }

    override suspend fun search(keyword: String, page: Int): SearchResult = withContext(Dispatchers.IO) {
        try {
            val results = api.search(keyword) ?: emptyList()
            SearchResult(
                items = results.map { it.toMovieItem() },
                page = page,
                hasNext = false
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw Exception(t.message ?: t.javaClass.simpleName, t)
        }
    }

    override suspend fun getDetail(slug: String): MovieDetail = withContext(Dispatchers.IO) {
        val loadResp: LoadResponse = try {
            api.load(slug)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "getDetail(${api.name}) error for $slug: ${t::class.java.simpleName}: ${t.message}", t)
            throw Exception(t.message ?: t.javaClass.simpleName, t)
        } ?: throw Exception("Không tải được thông tin từ ${api.name}")

        val detailType = when (loadResp.type) {
            TvType.Movie -> "single"
            TvType.Anime, TvType.AnimeMovie, TvType.OVA -> "hoathinh"
            else -> "series"
        }

        val servers = mutableListOf<EpisodeServer>()
        when (loadResp) {
            is MovieLoadResponse -> {
                val ep = EpisodeData(
                    id = "ep_1",
                    name = "Full",
                    slug = "full",
                    number = 1,
                    data = buildJsonObject { put("url", loadResp.dataUrl) }
                )
                servers.add(EpisodeServer(serverName = api.name, episodes = listOf(ep)))
            }

            is TvSeriesLoadResponse -> {
                val eps = mapEpisodes(loadResp.episodes)
                servers.add(EpisodeServer(serverName = api.name, episodes = eps))
            }

            is AnimeLoadResponse -> {
                loadResp.episodes.forEach { (dubStatus, epList) ->
                    if (epList.isNotEmpty()) {
                        val srvName = when (dubStatus) {
                            DubStatus.Subbed -> "${api.name} (Sub)"
                            DubStatus.Dubbed -> "${api.name} (Dub)"
                            else -> api.name
                        }
                        servers.add(EpisodeServer(serverName = srvName, episodes = mapEpisodes(epList)))
                    }
                }
            }
        }

        val statusStr = when ((loadResp as? TvSeriesLoadResponse)?.showStatus
            ?: (loadResp as? AnimeLoadResponse)?.showStatus) {
            ShowStatus.Completed -> "completed"
            ShowStatus.Ongoing -> "ongoing"
            else -> null
        }

        MovieDetail(
            slug = loadResp.url.ifBlank { slug },
            name = loadResp.name,
            originName = loadResp.name,
            thumbUrl = loadResp.backgroundPosterUrl ?: loadResp.posterUrl,
            posterUrl = loadResp.posterUrl,
            backdropUrl = loadResp.backgroundPosterUrl ?: loadResp.posterUrl,
            year = loadResp.year,
            type = detailType,
            status = statusStr,
            duration = loadResp.duration?.let { "$it phút" },
            description = loadResp.plot,
            actors = loadResp.actors?.map { it.actor.name } ?: emptyList(),
            castMembers = loadResp.actors?.map {
                CastMember(
                    name = it.actor.name,
                    character = it.roleString,
                    profileUrl = it.actor.image
                )
            } ?: emptyList(),
            genres = loadResp.tags ?: emptyList(),
            rating = loadResp.score?.toDouble(10),
            logoUrl = loadResp.logoUrl,
            episodes = servers
        )
    }

    private fun mapEpisodes(episodes: List<Episode>): List<EpisodeData> {
        return episodes.mapIndexed { idx, ep ->
            val epNum = ep.episode ?: (idx + 1)
            val epName = ep.name?.takeIf { it.isNotBlank() } ?: "Tập $epNum"
            EpisodeData(
                id = "cs3_ep_${ep.season ?: 1}_${epNum}_$idx",
                name = epName,
                slug = "ep_${epNum}_$idx",
                number = epNum,
                season = ep.season,
                overview = ep.description,
                thumbnail = ep.posterUrl,
                rating = ep.score?.toDouble(10),
                data = buildJsonObject { put("url", ep.data) }
            )
        }
    }

    suspend fun getAllStreams(episodeData: EpisodeData): List<Pair<String, EpisodeStream>> = withContext(Dispatchers.IO) {
        val rawData = episodeData.data?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: episodeData.slug

        val links = mutableListOf<ExtractorLink>()
        val subs = mutableListOf<SubtitleFile>()

        try {
            api.loadLinks(
                data = rawData,
                isCasting = false,
                subtitleCallback = { sub -> synchronized(subs) { subs.add(sub) } },
                callback = { link -> synchronized(links) { links.add(link) } }
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "getAllStreams(${api.name}) error (found ${links.size} links): ${t::class.java.simpleName}: ${t.message}", t)
            if (links.isEmpty()) {
                throw Exception(t.message ?: t.javaClass.simpleName, t)
            }
        }
        Log.d(TAG, "getAllStreams(${api.name}): ${links.size} link(s), ${subs.size} sub(s) for $rawData")

        val mappedSubs = subs.map { sub ->
            Subtitle(
                label = sub.lang,
                language = sub.langTag ?: sub.lang,
                url = sub.url,
                format = if (sub.url.contains(".vtt", ignoreCase = true)) "vtt" else "srt"
            )
        }

        val sortedLinks = links
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .sortedWith(
                compareByDescending<ExtractorLink> {
                    when (it.type) {
                        ExtractorLinkType.M3U8 -> 3
                        ExtractorLinkType.DASH -> 2
                        ExtractorLinkType.VIDEO -> 1
                        else -> 0
                    }
                }.thenByDescending { it.quality }
            )

        sortedLinks.map { link ->
            runCatching { api.getVideoInterceptor(link) }.getOrNull()?.let { interceptor ->
                CloudStreamVideoInterceptorRegistry.register(link.url, interceptor)
            }

            val streamType = when (link.type) {
                ExtractorLinkType.M3U8 -> "m3u8"
                ExtractorLinkType.DASH -> "dash"
                ExtractorLinkType.VIDEO -> if (link.url.contains(".mkv", ignoreCase = true)) "mkv" else "mp4"
                else -> if (link.url.contains(".m3u8", ignoreCase = true)) "m3u8" else "mp4"
            }

            val headers = link.headers.toMutableMap()
            if (link.referer.isNotBlank() && !headers.keys.any { it.equals("Referer", ignoreCase = true) }) {
                headers["Referer"] = link.referer
            }
            if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                headers["User-Agent"] = DEFAULT_ANDROID_UA
            }

            val qSuffix = if (link.quality > 0) " (${link.quality}p)" else ""
            val label = "${link.name.ifBlank { link.source.ifBlank { api.name } }}$qSuffix"
            label to EpisodeStream(
                type = streamType,
                url = link.url,
                headers = headers,
                subtitles = mappedSubs
            )
        }
    }

    override suspend fun getStream(episodeData: EpisodeData): EpisodeStream = withContext(Dispatchers.IO) {
        getAllStreams(episodeData).firstOrNull()?.second
            ?: throw Exception("Không tìm thấy luồng phát từ ${api.name}")
    }

    override suspend fun checkHealth(): PluginHealthStatus = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        return@withContext try {
            val firstPage = api.mainPage.firstOrNull()
            if (firstPage != null) {
                api.getMainPage(1, MainPageRequest(firstPage.name, firstPage.data, false))
            }
            PluginHealthStatus(status = "ok", latencyMs = System.currentTimeMillis() - start)
        } catch (e: Throwable) {
            PluginHealthStatus(status = "error", message = e.message, latencyMs = System.currentTimeMillis() - start)
        }
    }

    override fun close() {
        // Không giữ tài nguyên native cần đóng riêng
    }
}
