package com.jkhx.player.ui.screens.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.res.stringResource
import com.jkhx.player.R
import com.jkhx.player.ui.theme.AppTheme
import com.jkhx.player.ui.theme.ShapeTokens
import com.jkhx.player.JkhxApplication
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.model.CastMember
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.network.tmdb.TmdbConfig
import com.jkhx.player.settings.DeviceDisplayMode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.jkhx.player.ui.components.MovieCard
import com.jkhx.player.ui.theme.LocalDisplayMode
import com.jkhx.player.ui.theme.tvFocusableItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun setupActivePlayerSession(
    providerId: String,
    slug: String,
    detail: MovieDetail,
    server: EpisodeServer,
    episodeIndex: Int,
    episode: EpisodeData,
    rawName: String? = null,
    rawOriginName: String? = null,
    isDescending: Boolean = false
) {
    com.jkhx.player.ActivePlayerSession.providerId = providerId
    com.jkhx.player.ActivePlayerSession.metaProviderId = providerId
    com.jkhx.player.ActivePlayerSession.movieSlug = slug
    com.jkhx.player.ActivePlayerSession.movieName = detail.name
    com.jkhx.player.ActivePlayerSession.movieThumb = detail.backdropUrl ?: detail.posterUrl
    com.jkhx.player.ActivePlayerSession.tmdbId = detail.tmdbId
    com.jkhx.player.ActivePlayerSession.imdbId = detail.imdbId
    com.jkhx.player.ActivePlayerSession.originName = detail.originName
    com.jkhx.player.ActivePlayerSession.movieYear = detail.year
    com.jkhx.player.ActivePlayerSession.availableServers = detail.episodes
    com.jkhx.player.ActivePlayerSession.currentServerName = server.serverName
    com.jkhx.player.ActivePlayerSession.isDescending = isDescending
    val sortedEpisodes = if (isDescending) server.episodes.reversed() else server.episodes
    com.jkhx.player.ActivePlayerSession.episodes = sortedEpisodes
    com.jkhx.player.ActivePlayerSession.currentEpisodeIndex = episodeIndex
    com.jkhx.player.ActivePlayerSession.currentEpisode = episode
    com.jkhx.player.ActivePlayerSession.rawPluginName = rawName ?: detail.name
    com.jkhx.player.ActivePlayerSession.rawPluginOriginName = rawOriginName ?: detail.originName
    com.jkhx.player.ActivePlayerSession.movieDetail = detail
    com.jkhx.player.ActivePlayerSession.movieType = detail.type ?: "series"
    com.jkhx.player.ActivePlayerSession.customStream = null
    com.jkhx.player.ActivePlayerSession.activeUnifiedStream = null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    providerId: String,
    slug: String,
    onBack: () -> Unit,
    onMovieClick: ((providerId: String, slug: String) -> Unit)? = null,
    onSearchMovie: ((query: String) -> Unit)? = null,
    onPersonClick: ((personId: Long?, personName: String, profileUrl: String?) -> Unit)? = null,
    onPlayEpisode: (episode: EpisodeData) -> Unit
) {
    val context = LocalContext.current
    val pluginManager = JkhxApplication.instance.pluginManager
    val database = JkhxApplication.instance.database
    val historyDao = remember { database.historyDao() }
    val favoriteDao = remember { database.favoriteDao() }
    val coroutineScope = rememberCoroutineScope()
    val displayMode = LocalDisplayMode.current
    val isTablet = displayMode == DeviceDisplayMode.TABLET

    val allHistory by historyDao.getAllHistory().collectAsState(initial = emptyList())
    val isFavorite by favoriteDao.isFavorite("$providerId:$slug").collectAsState(initial = false)

    var movieDetail by remember { mutableStateOf<MovieDetail?>(null) }
    val watchHistory = remember(allHistory, providerId, slug, movieDetail?.tmdbId) {
        val tmdb = movieDetail?.tmdbId
        allHistory.firstOrNull { h ->
            h.id == "$providerId:$slug" ||
                h.movieSlug == slug ||
                (!tmdb.isNullOrBlank() && h.id == "tmdb:$tmdb") ||
                (slug.startsWith("tt", ignoreCase = true) && h.id == "imdb:$slug")
        }
    }
    var rawPluginName by remember { mutableStateOf<String?>(null) }
    var rawPluginOriginName by remember { mutableStateOf<String?>(null) }
    var providerDisplayName by remember(providerId) { mutableStateOf(providerId) }
    var selectedServerIndex by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val settingsManager = remember { JkhxApplication.instance.settingsManager }
    val isMovieSortDescending by settingsManager.isMovieEpisodeSortDescending.collectAsState()
    val isComicSortDescending by settingsManager.isComicEpisodeSortDescending.collectAsState()
    val listState = rememberLazyListState()

    // Danh sách 4 row phim gợi ý từ TMDB
    var actor1Movies by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var actor1Name by remember { mutableStateOf<String?>(null) }
    var actor2Movies by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var actor2Name by remember { mutableStateOf<String?>(null) }
    var genreMovies by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var genreName by remember { mutableStateOf<String?>(null) }
    var countryMovies by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var countryName by remember { mutableStateOf<String?>(null) }

    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 80
        }
    }
    val topBarAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.95f else 0f,
        animationSpec = tween(220),
        label = "detailTopBarAlpha"
    )

    LaunchedEffect(providerId, slug, refreshKey) {
        isLoading = true
        errorMessage = null
        try {
            val tmdbRepo = JkhxApplication.instance.tmdbRepository
            var baseDetail: MovieDetail? = null
            val plugin = pluginManager.getPlugin(providerId)

            if (plugin != null) {
                providerDisplayName = plugin.name
                var d = try {
                    plugin.getDetail(slug)
                } catch (e: Exception) {
                    null
                }

                if (d == null) {
                    val savedHist = try {
                        withContext(Dispatchers.IO) {
                            historyDao.getAllHistorySync().find { it.id == "$providerId:$slug" || it.movieSlug == slug }
                        }
                    } catch (_: Exception) { null }

                    if (savedHist != null && savedHist.movieName.isNotBlank()) {
                        val otherPlugins = pluginManager.getMovieTvPlugins().filter { it.id != providerId }
                        for (otherPlug in otherPlugins) {
                            try {
                                val sRes = otherPlug.search(savedHist.movieName, 1)
                                val match = sRes.items.firstOrNull { item ->
                                    item.name.equals(savedHist.movieName, ignoreCase = true) ||
                                    (!item.originName.isNullOrBlank() && item.originName.equals(savedHist.movieName, ignoreCase = true)) ||
                                    item.slug == slug
                                } ?: sRes.items.firstOrNull { item ->
                                    item.name.contains(savedHist.movieName, ignoreCase = true) ||
                                    savedHist.movieName.contains(item.name, ignoreCase = true)
                                }
                                if (match != null) {
                                    val otherDetail = otherPlug.getDetail(match.slug)
                                    if (otherDetail.episodes.isNotEmpty()) {
                                        d = otherDetail
                                        providerDisplayName = otherPlug.name
                                        break
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }

                if (d == null) {
                    throw Exception(context.getString(R.string.detail_load_error))
                }

                val slugTail = slug.substringAfterLast("__")
                val isDummy = d.name.isBlank() || d.name == slug || d.name == slugTail
                if (isDummy) {
                    val savedHist = try {
                        withContext(Dispatchers.IO) {
                            historyDao.getAllHistorySync().find { it.id == "$providerId:$slug" || it.movieSlug == slug }
                        }
                    } catch (_: Exception) { null }
                    if (savedHist != null && savedHist.movieName.isNotBlank()) {
                        d = d.copy(
                            name = savedHist.movieName,
                            originName = d.originName?.takeIf { it != slug && it != slugTail } ?: savedHist.movieName,
                            posterUrl = d.posterUrl ?: savedHist.thumbUrl,
                            backdropUrl = d.backdropUrl ?: savedHist.thumbUrl,
                            thumbUrl = d.thumbUrl ?: savedHist.thumbUrl
                        )
                    }
                }
                baseDetail = d
                rawPluginName = d.name
                rawPluginOriginName = d.originName
            } else if (providerId == "tmdb" || providerId.isBlank()) {
                providerDisplayName = "TMDB"
                // Phim điều hướng từ TMDB catalog hoặc recommendations
                val tmdbData = tmdbRepo.getTmdbDetail(slug)
                if (tmdbData != null) {
                    val mTitle = tmdbData.title ?: tmdbData.name ?: slug
                    val mOrigin = tmdbData.originalTitle ?: tmdbData.originalName
                    baseDetail = MovieDetail(
                        slug = slug,
                        name = mTitle,
                        originName = mOrigin,
                        posterUrl = TmdbConfig.proxiedImageUrl(tmdbData.posterPath, "w500"),
                        backdropUrl = TmdbConfig.proxiedImageUrl(tmdbData.backdropPath, "original"),
                        thumbUrl = TmdbConfig.proxiedImageUrl(tmdbData.backdropPath ?: tmdbData.posterPath, "w500"),
                        year = (tmdbData.releaseDate ?: tmdbData.firstAirDate)?.take(4)?.toIntOrNull(),
                        type = if (tmdbData.title != null) "single" else "series",
                        description = tmdbData.overview,
                        rating = tmdbData.voteAverage,
                        voteCount = tmdbData.voteCount,
                        tagline = tmdbData.tagline,
                        genres = tmdbData.genres.map { it.name },
                        countries = tmdbData.productionCountries.map { it.name },
                        castMembers = tmdbData.credits?.cast?.map { c ->
                            CastMember(
                                id = c.id,
                                name = c.name,
                                character = c.character,
                                profileUrl = TmdbConfig.proxiedImageUrl(c.profilePath, "w185")
                            )
                        } ?: emptyList(),
                        actors = tmdbData.credits?.cast?.map { it.name } ?: emptyList(),
                        directors = tmdbData.credits?.crew?.filter { it.job.equals("Director", ignoreCase = true) }?.map { it.name } ?: emptyList(),
                        tmdbId = tmdbData.id?.toString() ?: slug
                    )
                    rawPluginName = mTitle
                    rawPluginOriginName = mOrigin

                    // Thử tìm nguồn phát từ các plugin đang bật
                    val enabled = pluginManager.getEnabledPlugins()
                    for (plug in enabled) {
                        try {
                            val searchRes = plug.search(mTitle)
                            val candidateMovies = searchRes.items
                            val match = candidateMovies.firstOrNull { m ->
                                m.name.contains(mTitle, ignoreCase = true) || mTitle.contains(m.name, ignoreCase = true)
                            }
                            if (match != null) {
                                val d = plug.getDetail(match.slug)
                                if (d.episodes.isNotEmpty()) {
                                    baseDetail = baseDetail?.copy(episodes = d.episodes)
                                    break
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            }

            if (baseDetail == null) {
                throw Exception(context.getString(R.string.detail_source_not_enabled, providerId))
            }

            movieDetail = baseDetail
            isLoading = false

            // Tự động làm giàu metadata từ TMDB (bỏ qua truyện tranh / tiểu thuyết)
            val isBookOrComic = baseDetail.type.equals("comic", ignoreCase = true) ||
                baseDetail.type.equals("novel", ignoreCase = true)
            if (!isBookOrComic) {
                launch {
                    try {
                        var enriched = tmdbRepo.enrichMovieDetail(baseDetail)
                        // Nếu sau khi enrich, castMembers vẫn rỗng nhưng có danh sách tên diễn viên, tra cứu avatar cho top 12 diễn viên
                        if (enriched.castMembers.isEmpty() && enriched.actors.isNotEmpty()) {
                            val fetchedCast = enriched.actors.take(12).map { name ->
                                val (personId, profileUrl) = tmdbRepo.getActorProfile(name)
                                CastMember(id = personId, name = name, profileUrl = profileUrl)
                            }
                            if (fetchedCast.isNotEmpty()) {
                                enriched = enriched.copy(castMembers = fetchedCast)
                            }
                        }
                        movieDetail = enriched
                    } catch (_: Exception) {
                        // Giữ nguyên dữ liệu gốc từ plugin nếu TMDB gặp lỗi
                    }
                }
            }
        } catch (e: Exception) {
            errorMessage = e.message ?: context.getString(R.string.detail_load_error)
            isLoading = false
        }
    }

    // Tự động tải 4 row phim gợi ý từ TMDB sau khi có thông tin phim
    LaunchedEffect(movieDetail?.name, movieDetail?.tmdbId) {
        val detail = movieDetail ?: return@LaunchedEffect
        if (detail.type.equals("comic", ignoreCase = true) || detail.type.equals("novel", ignoreCase = true)) {
            return@LaunchedEffect
        }
        val isTv = detail.type.equals("series", ignoreCase = true) ||
                   detail.type.equals("tv", ignoreCase = true) ||
                   detail.type.equals("tvshows", ignoreCase = true) ||
                   detail.type.equals("hoathinh", ignoreCase = true)
        val tmdbRepo = JkhxApplication.instance.tmdbRepository

        val actor1 = detail.castMembers.getOrNull(0) ?: detail.actors.getOrNull(0)?.let { CastMember(name = it) }
        val actor2 = detail.castMembers.getOrNull(1) ?: detail.actors.getOrNull(1)?.let { CastMember(name = it) }

        // 1. Phim diễn viên 1
        launch {
            if (actor1 != null && actor1.name.isNotBlank()) {
                actor1Name = actor1.name
                val a1Id = actor1.id
                val movies = if (a1Id != null && a1Id > 0) {
                    tmdbRepo.getMoviesByPerson(a1Id)
                } else {
                    tmdbRepo.getMoviesByPersonName(actor1.name)
                }
                actor1Movies = movies.filter { it.tmdbId != detail.tmdbId && !it.name.equals(detail.name, ignoreCase = true) }
            } else {
                actor1Movies = emptyList()
                actor1Name = null
            }
        }

        // 2. Phim diễn viên 2
        launch {
            if (actor2 != null && actor2.name.isNotBlank()) {
                actor2Name = actor2.name
                val a2Id = actor2.id
                val movies = if (a2Id != null && a2Id > 0) {
                    tmdbRepo.getMoviesByPerson(a2Id)
                } else {
                    tmdbRepo.getMoviesByPersonName(actor2.name)
                }
                actor2Movies = movies.filter { it.tmdbId != detail.tmdbId && !it.name.equals(detail.name, ignoreCase = true) }
            } else {
                actor2Movies = emptyList()
                actor2Name = null
            }
        }

        // 3. Phim cùng thể loại
        val firstGenre = detail.genres.firstOrNull()
        if (!firstGenre.isNullOrBlank()) {
            genreName = firstGenre
            launch {
                val movies = tmdbRepo.getMoviesByGenreName(firstGenre, isTv = isTv)
                genreMovies = movies.filter { it.tmdbId != detail.tmdbId && !it.name.equals(detail.name, ignoreCase = true) }
            }
        } else {
            genreMovies = emptyList()
            genreName = null
        }

        // 4. Phim cùng quốc gia
        val firstCountry = detail.countries.firstOrNull()
        if (!firstCountry.isNullOrBlank()) {
            countryName = firstCountry
            launch {
                val movies = tmdbRepo.getMoviesByCountry(firstCountry, isTv = isTv)
                countryMovies = movies.filter { it.tmdbId != detail.tmdbId && !it.name.equals(detail.name, ignoreCase = true) }
            }
        } else {
            countryMovies = emptyList()
            countryName = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // --- LỚP 1: NỘI DUNG CUỘN TỪ ĐỈNH MÀN HÌNH (FULL BLEED TRÀN VIỀN) ---
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp
            )
        } else if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(AppTheme.dimens.space24),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(AppTheme.dimens.space16))
                Button(
                    onClick = onBack,
                    shape = ShapeTokens.Button,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.common_back))
                }
            }
        } else if (movieDetail != null) {
            val detail = movieDetail!!
            val isComic = detail.type == "comic" || pluginManager.isComicProvider(providerId)
            val isNovel = detail.type == "novel" || pluginManager.isNovelProvider(providerId)
            val isReadingContent = isComic || isNovel
            val isLive = detail.type == "live" || pluginManager.isLiveProvider(providerId)
            val isEpisodeSortDescending = if (isReadingContent) isComicSortDescending else isMovieSortDescending

            MovieDetailContent(
                providerId = providerId,
                slug = slug,
                detail = detail,
                providerDisplayName = providerDisplayName,
                watchHistory = watchHistory,
                isFavorite = isFavorite,
                onToggleFavorite = {
                    coroutineScope.launch(Dispatchers.IO) {
                        val favId = "$providerId:$slug"
                        if (isFavorite) {
                            favoriteDao.delete(favId)
                            com.jkhx.player.sync.SyncManager.getInstance(context).onFavoriteDeleted(favId)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, context.getString(R.string.detail_favorite_removed), Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            favoriteDao.insert(
                                FavoriteEntity(
                                    id = favId,
                                    providerId = providerId,
                                    movieSlug = slug,
                                    movieName = detail.name,
                                    thumbUrl = detail.backdropUrl ?: detail.posterUrl,
                                    addedAt = System.currentTimeMillis()
                                )
                            )
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, context.getString(R.string.detail_favorite_added), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onRefreshSources = { refreshKey++ },
                isRefreshing = isLoading && refreshKey > 0,
                onPlayEpisode = { srv, epIdx, ep, isDesc ->
                    setupActivePlayerSession(
                        providerId = providerId,
                        slug = slug,
                        detail = detail,
                        server = srv,
                        episodeIndex = epIdx,
                        episode = ep,
                        rawName = rawPluginName,
                        rawOriginName = rawPluginOriginName,
                        isDescending = isDesc
                    )
                    onPlayEpisode(ep)
                },
                onMovieClick = onMovieClick,
                onSearchMovie = onSearchMovie,
                onPersonClick = onPersonClick,
                actor1Movies = actor1Movies,
                actor1Name = actor1Name,
                actor2Movies = actor2Movies,
                actor2Name = actor2Name,
                genreMovies = genreMovies,
                genreName = genreName,
                countryMovies = countryMovies,
                countryName = countryName,
                isEpisodeSortDescending = isEpisodeSortDescending,
                onToggleEpisodeSort = {
                    if (isReadingContent) {
                        settingsManager.setComicEpisodeSortDescending(!isComicSortDescending)
                    } else {
                        settingsManager.setMovieEpisodeSortDescending(!isMovieSortDescending)
                    }
                },
                listState = listState,
                isComic = isComic,
                isNovel = isNovel,
                isLive = isLive
            )
        }

        // --- LỚP 2: FLOATING TRANSPARENT TOPBAR (TRÀN VIỀN ĐỈNH CHUẨN ĐIỆN ẢNH) ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .then(
                    if (isScrolled) {
                        Modifier.background(MaterialTheme.colorScheme.background.copy(alpha = topBarAlpha))
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xCC000000),
                                    Color(0x66000000),
                                    Color.Transparent
                                )
                            )
                        )
                    }
                )
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Nút quay lại tròn bán trong suốt Glassmorphic
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = AppTheme.colors.glassBackground,
                border = BorderStroke(1.dp, AppTheme.colors.glassBorder),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.detail_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Tiêu đề phim (hiện mượt khi cuộn hoặc hiển thị thanh lịch)
            if (isScrolled && movieDetail != null) {
                Text(
                    text = movieDetail!!.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

