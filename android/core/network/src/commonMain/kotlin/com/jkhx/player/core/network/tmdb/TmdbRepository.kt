package com.jkhx.player.core.network.tmdb

import com.jkhx.player.core.model.CastMember
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.model.PersonDetail
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.encodeUrlComponent
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

sealed class TmdbError {
    object MissingApiKey : TmdbError()
    object InvalidApiKey : TmdbError()
    data class HttpError(val code: Int, val message: String? = null) : TmdbError()
    data class NetworkError(val detail: String) : TmdbError()
    object ParseError : TmdbError()
}

data class TmdbSearchResult(
    val items: List<TmdbItemResult> = emptyList(),
    val error: TmdbError? = null
)

class TmdbRepository(
    private val client: HttpClient = createPlatformHttpClient(
        connectTimeoutMs = 12_000L,
        readTimeoutMs = 15_000L,
        useSmartProxyDns = true
    )
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun getTmdbDetail(
        tmdbId: String,
        type: String? = null,
        language: String = TmdbConfig.getAppLanguage()
    ): TmdbDetailResponse? = withContext(Dispatchers.IO) {
        val cleanId = tmdbId.trim()
        if (cleanId.isBlank()) return@withContext null

        val isTv = isTvType(type)
        val primaryMediaType = if (isTv) "tv" else "movie"
        val secondaryMediaType = if (isTv) "movie" else "tv"

        val cacheKey = "${primaryMediaType}_${cleanId}_${language}"
        TmdbCache.get(cacheKey)?.let { return@withContext it }

        var response = fetchEndpoint(primaryMediaType, cleanId, language)
        if (response == null) {
            response = fetchEndpoint(secondaryMediaType, cleanId, language)
        }

        if (response != null) {
            TmdbCache.put(cacheKey, response)
        }
        response
    }

    private fun isTvType(type: String?): Boolean {
        val t = type?.lowercase() ?: ""
        return t == "series" || t == "tv" || t == "tvshows" || t == "hoathinh"
    }

    private suspend fun fetchEndpoint(mediaType: String, tmdbId: String, language: String): TmdbDetailResponse? {
        val endpoint = "$mediaType/$tmdbId"
        val langCode = language.substringBefore("-").lowercase()
        val imageLanguages = listOf(langCode, "en", "null").distinct().joinToString(",")
        val params = mapOf(
            "language" to language,
            "append_to_response" to "credits,videos,external_ids,images",
            "include_image_language" to imageLanguages
        )
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return null
        return try {
            json.decodeFromString<TmdbDetailResponse>(bodyStr)
        } catch (_: Exception) {
            null
        }
    }

    private fun selectBestLogoUrl(tmdb: TmdbDetailResponse): String? {
        val logos = tmdb.images?.logos.orEmpty().filter { !it.filePath.isNullOrBlank() }
        if (logos.isEmpty()) return null
        val langCode = TmdbConfig.getAppLanguage().substringBefore("-").lowercase()
        val best = logos.minByOrNull { img ->
            val iso = img.iso6391?.lowercase()
            when {
                iso == langCode -> 0
                iso == "en" -> 1
                iso == null -> 2
                else -> 3
            }
        }
        return TmdbConfig.proxiedImageUrl(best?.filePath, "w500")
    }

    private suspend fun fetchExternalImdbId(mediaType: String, tmdbId: String): String? {
        val endpoint = "$mediaType/$tmdbId/external_ids"
        val bodyStr = fetchTmdbApi(endpoint, emptyMap()) ?: return null
        return try {
            val root = json.parseToJsonElement(bodyStr).jsonObject
            root["imdb_id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getTvSeasonDetails(
        tmdbId: String,
        seasonNumber: Int,
        language: String = TmdbConfig.getAppLanguage()
    ): TmdbSeasonResponse? = withContext(Dispatchers.IO) {
        val cleanId = tmdbId.trim()
        if (cleanId.isBlank() || seasonNumber < 0) return@withContext null

        val cacheKey = "tv_season_${cleanId}_${seasonNumber}_${language}"
        TmdbCache.getSeason(cacheKey)?.let { return@withContext it }

        val endpoint = "tv/$cleanId/season/$seasonNumber"
        val params = mapOf("language" to language)
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext null

        try {
            val response = json.decodeFromString<TmdbSeasonResponse>(bodyStr)
            TmdbCache.putSeason(cacheKey, response)
            response
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getImdbId(tmdbId: String, type: String? = null): String? = withContext(Dispatchers.IO) {
        val cleanId = tmdbId.trim()
        if (cleanId.isBlank()) return@withContext null

        val isTv = isTvType(type)
        val primaryMediaType = if (isTv) "tv" else "movie"
        val secondaryMediaType = if (isTv) "movie" else "tv"

        val cached = TmdbCache.get("${primaryMediaType}_${cleanId}_${TmdbConfig.getAppLanguage()}")
            ?: TmdbCache.get("${secondaryMediaType}_${cleanId}_${TmdbConfig.getAppLanguage()}")
        if (!cached?.effectiveImdbId.isNullOrBlank()) {
            return@withContext cached?.effectiveImdbId
        }

        var imdb = fetchExternalImdbId(primaryMediaType, cleanId)
        if (imdb.isNullOrBlank()) {
            imdb = fetchExternalImdbId(secondaryMediaType, cleanId)
        }
        if (!imdb.isNullOrBlank()) {
            return@withContext imdb
        }

        val detail = getTmdbDetail(cleanId, type)
        detail?.effectiveImdbId
    }

    suspend fun getActorProfile(actorName: String): Pair<Long?, String?> = withContext(Dispatchers.IO) {
        val clean = actorName.trim()
        if (clean.isBlank()) return@withContext null to null
        val params = mapOf(
            "query" to clean,
            "language" to TmdbConfig.getAppLanguage()
        )
        val searchBody = fetchTmdbApi("search/person", params) ?: return@withContext null to null
        try {
            val root = json.parseToJsonElement(searchBody).jsonObject
            val results = root["results"]?.jsonArray ?: return@withContext null to null
            val first = results.firstOrNull()?.jsonObject ?: return@withContext null to null
            val personId = first["id"]?.jsonPrimitive?.longOrNull
            val profilePath = first["profile_path"]?.jsonPrimitive?.contentOrNull
            val profileUrl = TmdbConfig.proxiedImageUrl(profilePath, "w185")
            personId to profileUrl
        } catch (_: Exception) {
            null to null
        }
    }

    suspend fun enrichMovieDetail(original: MovieDetail): MovieDetail = withContext(Dispatchers.Default) {
        var resolvedTmdbId = original.tmdbId?.trim()
        if (resolvedTmdbId.isNullOrBlank()) {
            val query = original.originName?.ifBlank { null } ?: original.name
            val searchedId = searchTmdbId(query, original.type)
            if (searchedId != null) {
                resolvedTmdbId = searchedId.toString()
            }
        }
        if (resolvedTmdbId.isNullOrBlank()) return@withContext original

        val tmdb = getTmdbDetail(resolvedTmdbId, original.type) ?: return@withContext original

        val tmdbTitle = tmdb.title ?: tmdb.name
        val tmdbOriginTitle = tmdb.originalTitle ?: tmdb.originalName
        val tmdbPoster = TmdbConfig.proxiedImageUrl(tmdb.posterPath, "w500")
        val tmdbBackdrop = TmdbConfig.proxiedImageUrl(tmdb.backdropPath, "original")

        val dateStr = tmdb.releaseDate ?: tmdb.firstAirDate
        val tmdbYear = dateStr?.take(4)?.toIntOrNull()

        val finalDescription = if (!tmdb.overview.isNullOrBlank()) {
            tmdb.overview.trim()
        } else {
            original.description
        }

        val castList = tmdb.credits?.cast?.map { c ->
            CastMember(
                id = c.id,
                name = c.name,
                character = c.character,
                profileUrl = TmdbConfig.proxiedImageUrl(c.profilePath, "w185")
            )
        } ?: emptyList()

        val actorNames = if (castList.isNotEmpty()) {
            castList.map { it.name }
        } else {
            original.actors
        }

        val tmdbGenres = if (tmdb.genres.isNotEmpty()) {
            tmdb.genres.map { it.name }
        } else {
            original.genres
        }

        val tmdbDirectors = tmdb.credits?.crew?.filter {
            it.job.equals("Director", ignoreCase = true)
        }?.map { it.name }?.filter { it.isNotBlank() } ?: emptyList()
        val directorsList = if (tmdbDirectors.isNotEmpty()) {
            tmdbDirectors
        } else {
            original.directors
        }

        val tmdbWriters = tmdb.credits?.crew?.filter {
            it.job.equals("Writer", ignoreCase = true) ||
                it.job.equals("Screenplay", ignoreCase = true) ||
                it.department.equals("Writing", ignoreCase = true)
        }?.map { it.name }?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
        val writersList = if (tmdbWriters.isNotEmpty()) {
            tmdbWriters
        } else {
            original.writers
        }

        val formattedDuration = tmdb.runtime?.takeIf { it > 0 }?.let { mins ->
            val h = mins / 60
            val m = mins % 60
            if (h > 0) "${h}g ${m}ph" else "${m}ph"
        } ?: original.duration

        val tmdbCountries = tmdb.productionCountries.map { it.name }.filter { it.isNotBlank() }
        val countriesList = if (tmdbCountries.isNotEmpty()) {
            tmdbCountries
        } else {
            original.countries
        }

        val trailerKey = tmdb.videos?.results?.firstOrNull {
            it.site.equals("YouTube", ignoreCase = true) &&
                (it.type.equals("Trailer", ignoreCase = true) || it.type.equals("Teaser", ignoreCase = true))
        }?.key ?: tmdb.videos?.results?.firstOrNull { it.site.equals("YouTube", ignoreCase = true) }?.key

        val finalName = if (original.name.isNotBlank()) {
            original.name
        } else if (!tmdbTitle.isNullOrBlank()) {
            tmdbTitle
        } else {
            original.name
        }

        val finalOriginName = if (!original.originName.isNullOrBlank()) {
            original.originName
        } else if (!tmdbOriginTitle.isNullOrBlank()) {
            tmdbOriginTitle
        } else {
            original.originName
        }

        val isSeries = original.type.equals("series", ignoreCase = true) ||
            original.type.equals("tv", ignoreCase = true) ||
            original.type.equals("tvshows", ignoreCase = true) ||
            original.type.equals("hoathinh", ignoreCase = true) ||
            original.episodes.any { server -> server.episodes.size > 1 || server.episodes.any { (it.season ?: 0) > 0 } }

        val enrichedEpisodes = if (original.episodes.isNotEmpty()) {
            if (isSeries) {
                val allSeasons = original.episodes.flatMap { it.episodes }
                    .mapNotNull { it.season?.takeIf { s -> s > 0 } }
                    .distinct()
                    .ifEmpty { listOf(1) }

                val seasonDetailsMap = mutableMapOf<Int, TmdbSeasonResponse>()
                for (sNum in allSeasons) {
                    val sDetail = getTvSeasonDetails(resolvedTmdbId, sNum)
                    if (sDetail != null) {
                        seasonDetailsMap[sNum] = sDetail
                    }
                }

                original.episodes.map { server ->
                    server.copy(
                        episodes = server.episodes.mapIndexed { idx, ep ->
                            val sNum = ep.season?.takeIf { it > 0 } ?: 1
                            val epNum = ep.number ?: (idx + 1)
                            val tmdbSeason = seasonDetailsMap[sNum]
                            val tmdbEp = tmdbSeason?.episodes?.firstOrNull { it.episodeNumber == epNum }
                                ?: tmdbSeason?.episodes?.getOrNull(idx)

                            if (tmdbEp != null) {
                                ep.copy(
                                    name = tmdbEp.name?.takeIf { it.isNotBlank() } ?: ep.name,
                                    releaseDate = tmdbEp.airDate ?: ep.releaseDate,
                                    rating = tmdbEp.voteAverage?.takeIf { it > 0.0 } ?: ep.rating,
                                    overview = tmdbEp.overview?.takeIf { it.isNotBlank() } ?: ep.overview,
                                    thumbnail = tmdbEp.stillPath?.let { TmdbConfig.proxiedImageUrl(it, "w500") } ?: ep.thumbnail
                                )
                            } else {
                                ep
                            }
                        }
                    )
                }
            } else {
                original.episodes.map { server ->
                    server.copy(
                        episodes = server.episodes.map { ep ->
                            ep.copy(
                                name = ep.name.takeIf { it.isNotBlank() && !it.equals("phim lẻ", true) && !it.equals("full", true) }
                                    ?: tmdbTitle ?: original.name,
                                releaseDate = tmdb.releaseDate ?: original.year?.toString() ?: ep.releaseDate,
                                rating = tmdb.voteAverage ?: original.rating ?: ep.rating,
                                overview = tmdb.overview?.takeIf { it.isNotBlank() } ?: original.description ?: ep.overview,
                                thumbnail = tmdbBackdrop ?: tmdbPoster ?: ep.thumbnail
                            )
                        }
                    )
                }
            }
        } else {
            original.episodes
        }

        val tmdbLogo = selectBestLogoUrl(tmdb)
        original.copy(
            name = finalName,
            originName = finalOriginName,
            posterUrl = tmdbPoster ?: original.posterUrl,
            backdropUrl = tmdbBackdrop ?: original.backdropUrl ?: original.posterUrl,
            thumbUrl = tmdbBackdrop ?: original.thumbUrl,
            year = tmdbYear ?: original.year,
            duration = formattedDuration,
            description = finalDescription,
            rating = tmdb.voteAverage ?: original.rating,
            voteCount = tmdb.voteCount ?: original.voteCount,
            tagline = tmdb.tagline?.ifBlank { null } ?: original.tagline,
            actors = actorNames,
            castMembers = castList,
            directors = directorsList,
            writers = writersList,
            countries = countriesList,
            genres = tmdbGenres,
            tmdbId = resolvedTmdbId,
            imdbId = tmdb.effectiveImdbId ?: original.imdbId,
            logoUrl = original.logoUrl?.takeIf { it.isNotBlank() } ?: tmdbLogo,
            trailerUrl = trailerKey?.let { "https://www.youtube.com/watch?v=$it" } ?: original.trailerUrl,
            episodes = enrichedEpisodes
        )
    }

    suspend fun enrichMovieItem(item: MovieItem): MovieItem = withContext(Dispatchers.Default) {
        if (!TmdbConfig.hasApiKey()) return@withContext item
        var resolvedTmdbId = item.tmdbId?.trim()
        if (resolvedTmdbId.isNullOrBlank()) {
            val query = item.originName?.ifBlank { null } ?: item.name
            val searchedId = searchTmdbId(query, item.type)
            if (searchedId != null) {
                resolvedTmdbId = searchedId.toString()
            }
        }
        if (resolvedTmdbId.isNullOrBlank()) return@withContext item

        val tmdb = getTmdbDetail(resolvedTmdbId, item.type) ?: return@withContext item
        val tmdbPoster = TmdbConfig.proxiedImageUrl(tmdb.posterPath, "w500")
        val tmdbBackdrop = TmdbConfig.proxiedImageUrl(tmdb.backdropPath, "original")
        val tmdbTitle = tmdb.title ?: tmdb.name
        val tmdbOriginTitle = tmdb.originalTitle ?: tmdb.originalName
        val dateStr = tmdb.releaseDate ?: tmdb.firstAirDate
        val tmdbYear = dateStr?.take(4)?.toIntOrNull()
        val tmdbCountry = tmdb.productionCountries.firstOrNull()?.name
        val tmdbOverview = tmdb.overview?.trim()?.takeIf { it.isNotBlank() }
        val tmdbRuntime = tmdb.runtime?.takeIf { it > 0 }
        val tmdbGenres = tmdb.genres.map { it.name.trim() }.filter { it.isNotBlank() }
        val tmdbStatus = tmdb.status?.trim()?.takeIf { it.isNotBlank() }
        val tmdbLogo = selectBestLogoUrl(tmdb)

        val finalName = if (item.name.isNotBlank()) item.name else if (!tmdbTitle.isNullOrBlank()) tmdbTitle else item.name
        val finalOrigin = if (!item.originName.isNullOrBlank()) item.originName else tmdbOriginTitle

        val hadExplicitTmdbId = !item.tmdbId.isNullOrBlank()
        val finalPoster = if (hadExplicitTmdbId) {
            tmdbPoster ?: item.posterUrl
        } else {
            item.posterUrl?.ifBlank { null } ?: tmdbPoster
        }
        val finalThumb = if (hadExplicitTmdbId) {
            tmdbBackdrop ?: item.thumbUrl
        } else {
            item.thumbUrl?.takeIf { it.isNotBlank() && it != item.posterUrl } ?: tmdbBackdrop ?: item.thumbUrl
        }

        val existingRating = item.rating?.takeIf { it > 0.0 }
        val keepImdbMarker = !hadExplicitTmdbId && existingRating != null && item.slug.contains(Regex("""tt\d+"""))

        item.copy(
            name = finalName,
            originName = finalOrigin,
            posterUrl = finalPoster,
            thumbUrl = finalThumb,
            year = item.year ?: tmdbYear,
            rating = existingRating ?: tmdb.voteAverage,
            category = item.category?.takeIf { it.isNotBlank() } ?: tmdbGenres.firstOrNull(),
            tmdbId = if (keepImdbMarker) item.tmdbId else resolvedTmdbId,
            country = item.country ?: tmdbCountry,
            overview = item.overview?.takeIf { it.isNotBlank() } ?: tmdbOverview,
            runtime = item.runtime?.takeIf { it > 0 } ?: tmdbRuntime,
            genres = if (item.genres.isNotEmpty()) item.genres else tmdbGenres,
            status = item.status?.takeIf { it.isNotBlank() } ?: tmdbStatus,
            logoUrl = item.logoUrl?.takeIf { it.isNotBlank() } ?: tmdbLogo
        )
    }

    suspend fun resolveLogoUrl(
        tmdbId: String? = null,
        title: String? = null,
        originName: String? = null,
        type: String? = null
    ): String? = withContext(Dispatchers.Default) {
        if (!TmdbConfig.hasApiKey()) return@withContext null
        var resolvedId = tmdbId?.trim()?.takeIf { it.isNotBlank() }
        if (resolvedId == null) {
            val query = originName?.trim()?.takeIf { it.isNotBlank() }
                ?: title?.trim()?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            resolvedId = searchTmdbId(query, type)?.toString()
        }
        if (resolvedId.isNullOrBlank()) return@withContext null
        val tmdb = getTmdbDetail(resolvedId, type) ?: return@withContext null
        selectBestLogoUrl(tmdb)
    }

    suspend fun searchTmdbId(query: String, type: String? = null): Long? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext null
        val isTv = isTvType(type)
        val lang = TmdbConfig.getAppLanguage()
        val cacheKey = "${if (isTv) "tv" else "movie"}_${clean.lowercase()}_$lang"
        TmdbCache.getSearchId(cacheKey)?.let { cached ->
            return@withContext if (cached > 0L) cached else null
        }

        val endpoint = if (isTv) "search/tv" else "search/movie"
        val params = mapOf(
            "query" to clean,
            "language" to lang
        )
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext null
        try {
            val root = json.parseToJsonElement(bodyStr).jsonObject
            val results = root["results"]?.jsonArray
            val first = results?.firstOrNull()?.jsonObject
            val foundId = first?.get("id")?.jsonPrimitive?.longOrNull
            TmdbCache.putSearchId(cacheKey, foundId ?: -1L)
            foundId
        } catch (_: Exception) {
            null
        }
    }

    suspend fun searchTmdb(
        query: String,
        type: String? = null,
        language: String = TmdbConfig.getAppLanguage()
    ): List<TmdbItemResult> = searchTmdbDetailed(query, type, language).items

    suspend fun searchTmdbDetailed(
        query: String,
        type: String? = null,
        language: String = TmdbConfig.getAppLanguage()
    ): TmdbSearchResult = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext TmdbSearchResult()
        val endpoint = when (type?.lowercase()) {
            "movie" -> "search/movie"
            "series", "tv" -> "search/tv"
            else -> "search/multi"
        }
        val params = mapOf(
            "query" to clean,
            "language" to language
        )
        val (bodyStr, error) = fetchTmdbApiDetailed(endpoint, params)
        if (error != null || bodyStr == null) {
            return@withContext TmdbSearchResult(emptyList(), error)
        }
        try {
            val paged = json.decodeFromString<TmdbPagedResponse>(bodyStr)
            TmdbSearchResult(paged.results.filter { it.mediaType != "person" }, null)
        } catch (e: Exception) {
            println("TmdbRepository: JSON parse error: ${e.message}")
            TmdbSearchResult(emptyList(), TmdbError.ParseError)
        }
    }

    suspend fun testApiKey(apiKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) return@withContext false to "API Key không được để trống"
        val target = "https://api.themoviedb.org/3/configuration?api_key=$key"
        val start = currentTimeMillis()
        try {
            val resp = client.get(target) {
                header("User-Agent", "Mozilla/5.0 (Linux; Android 14) JkhxPlayer/1.0")
            }
            val latency = currentTimeMillis() - start
            val body = resp.bodyAsText()
            if (resp.status.isSuccess() && !body.contains("status_code")) {
                true to "Kết nối thành công (${latency}ms)"
            } else {
                val msg = if (body.contains("Invalid API key") || resp.status.value == 401) {
                    "API Key không hợp lệ (TMDB từ chối)"
                } else {
                    "Lỗi HTTP ${resp.status.value} (${latency}ms)"
                }
                false to msg
            }
        } catch (e: Exception) {
            val latency = currentTimeMillis() - start
            false to (e.message?.take(50) ?: "Không thể kết nối đến TMDB (${latency}ms)")
        }
    }

    private suspend fun fetchHttpStringDetailed(url: String, bearerToken: String? = null): Pair<String?, TmdbError?> {
        return try {
            val resp = client.get(url) {
                header("User-Agent", "Mozilla/5.0 (Linux; Android 14) JkhxPlayer/1.0")
                header("Accept", "application/json")
                if (!bearerToken.isNullOrBlank()) {
                    header("Authorization", "Bearer $bearerToken")
                }
            }
            val body = resp.bodyAsText()
            when {
                resp.status.isSuccess() -> body to null
                resp.status.value == 401 -> {
                    println("TmdbRepository: TMDB HTTP 401 Invalid API Key")
                    null to TmdbError.InvalidApiKey
                }
                else -> {
                    println("TmdbRepository: TMDB HTTP ${resp.status.value}: ${resp.status.description}")
                    null to TmdbError.HttpError(resp.status.value, resp.status.description)
                }
            }
        } catch (e: Exception) {
            println("TmdbRepository: TMDB network/proxy error: ${e.message}")
            null to TmdbError.NetworkError(e.message ?: "Connection failed")
        }
    }

    suspend fun fetchTmdbApiDetailed(endpoint: String, params: Map<String, String>): Pair<String?, TmdbError?> {
        val activeKey = TmdbConfig.apiKey.trim().ifBlank { TmdbConfig.DEFAULT_API_KEY }
        if (activeKey.isBlank()) {
            println("TmdbRepository: TMDB API Key is missing")
            return null to TmdbError.MissingApiKey
        }
        if (activeKey.startsWith("eyJ")) {
            val cleanEndpoint = endpoint.trimStart('/')
            val query = params.entries.joinToString("&") { (k, v) ->
                "${encodeUrlComponent(k)}=${encodeUrlComponent(v)}"
            }
            val url = if (query.isNotEmpty()) {
                "https://api.themoviedb.org/3/$cleanEndpoint?$query"
            } else {
                "https://api.themoviedb.org/3/$cleanEndpoint"
            }
            return fetchHttpStringDetailed(url, bearerToken = activeKey)
        }
        val directUrl = TmdbConfig.buildApiUrl(endpoint, params)
        return fetchHttpStringDetailed(directUrl)
    }

    suspend fun fetchTmdbApi(endpoint: String, params: Map<String, String>): String? {
        return fetchTmdbApiDetailed(endpoint, params).first
    }

    private fun parseMoviesFromJson(bodyStr: String, defaultType: String? = null): List<MovieItem> {
        return try {
            val root = json.parseToJsonElement(bodyStr).jsonObject
            val results = root["results"]?.jsonArray ?: root["cast"]?.jsonArray ?: return emptyList()
            results.mapNotNull { element ->
                try {
                    val obj = element.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull
                    val movieName = title ?: name ?: return@mapNotNull null
                    val origin = obj["original_title"]?.jsonPrimitive?.contentOrNull ?: obj["original_name"]?.jsonPrimitive?.contentOrNull
                    val posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                    val backdropPath = obj["backdrop_path"]?.jsonPrimitive?.contentOrNull
                    val dateStr = obj["release_date"]?.jsonPrimitive?.contentOrNull ?: obj["first_air_date"]?.jsonPrimitive?.contentOrNull
                    val year = dateStr?.take(4)?.toIntOrNull()
                    val voteAvg = obj["vote_average"]?.jsonPrimitive?.doubleOrNull
                    val mediaType = obj["media_type"]?.jsonPrimitive?.contentOrNull
                    val type = when {
                        mediaType != null -> if (mediaType == "movie") "movie" else "series"
                        title != null -> "movie"
                        defaultType != null -> defaultType
                        else -> "series"
                    }
                    MovieItem(
                        slug = movieName,
                        name = movieName,
                        originName = origin,
                        posterUrl = TmdbConfig.proxiedImageUrl(posterPath, "w500"),
                        thumbUrl = TmdbConfig.proxiedImageUrl(backdropPath ?: posterPath, "w500"),
                        year = year,
                        type = type,
                        rating = voteAvg,
                        providerId = "tmdb",
                        tmdbId = id.toString()
                    )
                } catch (_: Exception) {
                    null
                }
            }.distinctBy { it.tmdbId ?: it.slug }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getMoviesByPerson(
        personId: Long,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val endpoint = "person/$personId/combined_credits"
        val params = mapOf("language" to language)
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext emptyList()
        parseMoviesFromJson(bodyStr).take(15)
    }

    suspend fun getMoviesByPersonName(
        personName: String,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val clean = personName.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val params = mapOf(
            "query" to clean,
            "language" to language
        )
        val searchBody = fetchTmdbApi("search/person", params) ?: return@withContext emptyList()
        val personId = try {
            val root = json.parseToJsonElement(searchBody).jsonObject
            val results = root["results"]?.jsonArray ?: return@withContext emptyList()
            results.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull
        } catch (_: Exception) {
            null
        } ?: return@withContext emptyList()

        getMoviesByPerson(personId, language)
    }

    suspend fun getPersonDetail(
        personId: Long?,
        personName: String,
        language: String = TmdbConfig.getAppLanguage()
    ): PersonDetail? = withContext(Dispatchers.IO) {
        if (!TmdbConfig.hasApiKey()) return@withContext null

        var resolvedId = personId?.takeIf { it > 0L }
        if (resolvedId == null) {
            val clean = personName.trim()
            if (clean.isBlank()) return@withContext null
            val searchBody = fetchTmdbApi("search/person", mapOf("query" to clean, "language" to language))
                ?: return@withContext null
            resolvedId = try {
                val root = json.parseToJsonElement(searchBody).jsonObject
                root["results"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull
            } catch (_: Exception) {
                null
            }
        }
        if (resolvedId == null || resolvedId <= 0L) return@withContext null

        val primaryBody = fetchTmdbApi(
            endpoint = "person/$resolvedId",
            params = mapOf(
                "language" to language,
                "append_to_response" to "combined_credits"
            )
        ) ?: return@withContext null

        val detail = try {
            json.decodeFromString<TmdbPersonDetailResponse>(primaryBody)
        } catch (_: Exception) {
            return@withContext null
        }

        // Fallback tiểu sử tiếng Anh nếu tiếng Việt trên TMDB bị trống
        var finalBio = detail.biography?.trim()?.takeIf { it.isNotBlank() }
        if (finalBio == null && !language.startsWith("en", ignoreCase = true)) {
            val enBody = fetchTmdbApi("person/$resolvedId", mapOf("language" to "en-US"))
            if (enBody != null) {
                finalBio = try {
                    json.decodeFromString<TmdbPersonDetailResponse>(enBody).biography?.trim()?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
            }
        }

        val allCredits = (detail.combinedCredits?.cast.orEmpty() + detail.combinedCredits?.crew.orEmpty())
            .filter { (it.title ?: it.name)?.isNotBlank() == true }

        fun List<TmdbPersonCreditItem>.toMovieCredits(resolvedType: String): List<MovieItem> {
            return this
                .distinctBy { it.id }
                .sortedWith(
                    compareByDescending<TmdbPersonCreditItem> { !it.posterPath.isNullOrBlank() }
                        .thenByDescending { it.popularity ?: 0.0 }
                        .thenByDescending { it.voteCount ?: 0 }
                )
                .take(40)
                .map { c ->
                    val displayTitle = (c.title ?: c.name ?: "").trim()
                    val origin = (c.originalTitle ?: c.originalName)?.trim()
                    val dateStr = c.releaseDate ?: c.firstAirDate
                    val year = dateStr?.take(4)?.toIntOrNull()
                    val roleLabel = c.character?.trim()?.takeIf { it.isNotBlank() }
                        ?: c.job?.trim()?.takeIf { it.isNotBlank() }
                    MovieItem(
                        slug = displayTitle,
                        name = displayTitle,
                        originName = origin,
                        posterUrl = TmdbConfig.proxiedImageUrl(c.posterPath, "w342"),
                        thumbUrl = TmdbConfig.proxiedImageUrl(c.backdropPath ?: c.posterPath, "w500"),
                        year = year,
                        type = resolvedType,
                        rating = c.voteAverage?.takeIf { it > 0.0 },
                        category = roleLabel,
                        providerId = "tmdb",
                        tmdbId = c.id.toString()
                    )
                }
        }

        val movies = allCredits
            .filter { it.mediaType.equals("movie", ignoreCase = true) || (it.mediaType == null && !it.title.isNullOrBlank()) }
            .toMovieCredits("single")
        val tvShows = allCredits
            .filter { it.mediaType.equals("tv", ignoreCase = true) || (it.mediaType == null && !it.name.isNullOrBlank() && it.title.isNullOrBlank()) }
            .toMovieCredits("series")

        val featuredBackdropPath = allCredits
            .filter { !it.backdropPath.isNullOrBlank() }
            .maxWithOrNull(
                compareBy<TmdbPersonCreditItem> { it.popularity ?: 0.0 }
                    .thenBy { it.voteCount ?: 0 }
            )?.backdropPath

        PersonDetail(
            tmdbId = detail.id,
            name = detail.name?.trim()?.takeIf { it.isNotBlank() } ?: personName,
            profileUrl = TmdbConfig.proxiedImageUrl(detail.profilePath, "w500"),
            featuredBackdropUrl = TmdbConfig.proxiedImageUrl(featuredBackdropPath, "w1280"),
            knownForDepartment = detail.knownForDepartment?.trim()?.takeIf { it.isNotBlank() },
            biography = finalBio,
            birthday = detail.birthday?.trim()?.takeIf { it.isNotBlank() },
            deathday = detail.deathday?.trim()?.takeIf { it.isNotBlank() },
            placeOfBirth = detail.placeOfBirth?.trim()?.takeIf { it.isNotBlank() },
            movieCredits = movies,
            tvCredits = tvShows
        )
    }

    suspend fun getMoviesByGenre(
        genreId: Int,
        isTv: Boolean = false,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val params = mapOf(
            "language" to language,
            "with_genres" to genreId.toString(),
            "sort_by" to "popularity.desc"
        )
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext emptyList()
        parseMoviesFromJson(bodyStr, if (isTv) "series" else "movie").take(15)
    }

    suspend fun getMoviesByGenreName(
        genreName: String,
        isTv: Boolean = false,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val genreId = resolveGenreId(genreName, isTv)
        if (genreId != null) {
            getMoviesByGenre(genreId, isTv, language)
        } else {
            emptyList()
        }
    }

    fun resolveGenreId(name: String, isTv: Boolean = false): Int? {
        val n = name.trim().lowercase()
        return when {
            n.contains("hành động") || n.contains("action") -> if (isTv) 10759 else 28
            n.contains("phiêu lưu") || n.contains("adventure") -> if (isTv) 10759 else 12
            n.contains("hoạt hình") || n.contains("animation") || n.contains("anime") -> 16
            n.contains("hài") || n.contains("comedy") -> 35
            n.contains("tội phạm") || n.contains("crime") || n.contains("hình sự") -> 80
            n.contains("tài liệu") || n.contains("documentary") -> 99
            n.contains("chính kịch") || n.contains("drama") || n.contains("tâm lý") -> 18
            n.contains("gia đình") || n.contains("family") -> if (isTv) 10762 else 10751
            n.contains("giả tưởng") || n.contains("fantasy") || n.contains("kỳ ảo") -> if (isTv) 10765 else 14
            n.contains("lịch sử") || n.contains("history") || n.contains("cổ trang") -> 36
            n.contains("kinh dị") || n.contains("horror") -> 27
            n.contains("âm nhạc") || n.contains("music") -> 10402
            n.contains("bí ẩn") || n.contains("mystery") -> 9648
            n.contains("lãng mạn") || n.contains("tình cảm") || n.contains("romance") -> 10749
            n.contains("khoa học") || n.contains("viễn tưởng") || n.contains("sci-fi") -> if (isTv) 10765 else 878
            n.contains("gay cấn") || n.contains("thriller") || n.contains("hồi hộp") -> 53
            n.contains("chiến tranh") || n.contains("war") -> if (isTv) 10768 else 10752
            n.contains("miền tây") || n.contains("western") -> 37
            n.contains("võ thuật") || n.contains("kiếm hiệp") -> 28
            else -> GENRES.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id?.takeIf { it > 0 }
        }
    }

    suspend fun getMoviesByCountry(
        countryNameOrIso: String,
        isTv: Boolean = false,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val iso = resolveCountryIso(countryNameOrIso) ?: return@withContext emptyList()
        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val params = mapOf(
            "language" to language,
            "with_origin_country" to iso,
            "sort_by" to "popularity.desc"
        )
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext emptyList()
        parseMoviesFromJson(bodyStr, if (isTv) "series" else "movie").take(15)
    }

    fun resolveCountryIso(country: String): String? {
        val c = country.trim().lowercase()
        return when {
            c.length == 2 -> country.trim().uppercase()
            c.contains("hàn") || c.contains("korea") -> "KR"
            c.contains("trung") || c.contains("china") -> "CN"
            c.contains("nhật") || c.contains("japan") -> "JP"
            c.contains("mỹ") || c.contains("hoa kỳ") || c.contains("united states") || c.contains("usa") || c.contains("âu mỹ") -> "US"
            c.contains("việt") || c.contains("vietnam") -> "VN"
            c.contains("thái") || c.contains("thailand") -> "TH"
            c.contains("hồng kông") || c.contains("hong kong") -> "HK"
            c.contains("đài loan") || c.contains("taiwan") -> "TW"
            c.contains("anh") || c.contains("united kingdom") || c.contains("uk") -> "GB"
            c.contains("pháp") || c.contains("france") -> "FR"
            c.contains("ấn độ") || c.contains("india") -> "IN"
            c.contains("tây ban nha") || c.contains("spain") -> "ES"
            c.contains("đức") || c.contains("germany") -> "DE"
            c.contains("ý") || c.contains("italy") -> "IT"
            c.contains("nga") || c.contains("russia") -> "RU"
            c.contains("canada") -> "CA"
            c.contains("úc") || c.contains("australia") -> "AU"
            else -> null
        }
    }

    suspend fun getCatalogMovies(
        catalogId: String,
        page: Int = 1,
        genreId: Int? = null,
        language: String = TmdbConfig.getAppLanguage()
    ): List<MovieItem> = withContext(Dispatchers.IO) {
        val (endpoint, params) = resolveCatalogEndpoint(catalogId, page, genreId, language)
        val bodyStr = fetchTmdbApi(endpoint, params) ?: return@withContext emptyList()
        val defaultType = if (catalogId.contains("tv")) "series" else "movie"
        parseMoviesFromJson(bodyStr, defaultType)
    }

    private fun resolveCatalogEndpoint(
        catalogId: String,
        page: Int,
        genreId: Int?,
        language: String
    ): Pair<String, Map<String, String>> {
        val baseParams = mutableMapOf(
            "language" to language,
            "page" to page.toString()
        )
        if (genreId != null && genreId > 0) {
            baseParams["with_genres"] = genreId.toString()
        }

        return when (catalogId) {
            "tmdb_movie_popular" -> "movie/popular" to baseParams
            "tmdb_movie_now_playing" -> "movie/now_playing" to baseParams
            "tmdb_movie_upcoming" -> "movie/upcoming" to baseParams
            "tmdb_movie_top_rated" -> "movie/top_rated" to baseParams
            "tmdb_tv_popular" -> "tv/popular" to baseParams
            "tmdb_tv_airing_today" -> "tv/airing_today" to baseParams
            "tmdb_tv_on_the_air" -> "tv/on_the_air" to baseParams
            "tmdb_tv_top_rated" -> "tv/top_rated" to baseParams
            "tmdb_now_playing" -> "movie/now_playing" to baseParams
            "tmdb_top_rated" -> "movie/top_rated" to baseParams
            "tmdb_on_the_air" -> "tv/on_the_air" to baseParams
            "tmdb_popular_movie" -> "movie/popular" to baseParams
            "tmdb_popular_series" -> "tv/popular" to baseParams
            else -> "movie/popular" to baseParams
        }
    }

    companion object {
        val CATALOGS = listOf(
            TmdbCatalogDefinition("tmdb_movie_popular", "Phổ biến", "movie", "🌟"),
            TmdbCatalogDefinition("tmdb_movie_now_playing", "Đang chiếu rạp", "movie", "🍿"),
            TmdbCatalogDefinition("tmdb_movie_upcoming", "Sắp chiếu", "movie", "⏳"),
            TmdbCatalogDefinition("tmdb_movie_top_rated", "Đánh giá cao nhất", "movie", "🏆"),
            TmdbCatalogDefinition("tmdb_tv_popular", "Phổ biến", "series", "🌟"),
            TmdbCatalogDefinition("tmdb_tv_airing_today", "Phát sóng hôm nay", "series", "📺"),
            TmdbCatalogDefinition("tmdb_tv_on_the_air", "Đang phát sóng", "series", "🔥"),
            TmdbCatalogDefinition("tmdb_tv_top_rated", "Đánh giá cao nhất", "series", "🏆")
        )

        val GENRES = listOf(
            TmdbGenre(0, "Tất cả thể loại"),
            TmdbGenre(28, "Hành Động"),
            TmdbGenre(12, "Phiêu Lưu"),
            TmdbGenre(16, "Hoạt Hình"),
            TmdbGenre(35, "Hài Hước"),
            TmdbGenre(80, "Tội Phạm"),
            TmdbGenre(99, "Tài Liệu"),
            TmdbGenre(18, "Chính Kịch"),
            TmdbGenre(10751, "Gia Đình"),
            TmdbGenre(14, "Giả Tưởng"),
            TmdbGenre(36, "Lịch Sử"),
            TmdbGenre(27, "Kinh Dị"),
            TmdbGenre(10402, "Âm Nhạc"),
            TmdbGenre(9648, "Bí Ẩn"),
            TmdbGenre(10749, "Lãng Mạn"),
            TmdbGenre(878, "Khoa Học Viễn Tưởng"),
            TmdbGenre(53, "Gay Cấn"),
            TmdbGenre(10752, "Chiến Tranh"),
            TmdbGenre(37, "Miền Tây")
        )
    }
}
