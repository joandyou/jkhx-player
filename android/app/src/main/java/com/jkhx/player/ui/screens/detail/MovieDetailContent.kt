package com.jkhx.player.ui.screens.detail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jkhx.player.R
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.CastMember
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.ui.screens.player.formatTime
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.ui.components.MovieCard
import com.jkhx.player.ui.theme.AppTheme
import com.jkhx.player.ui.theme.ShapeTokens
import com.jkhx.player.ui.theme.tvFocusableItem

data class SeasonGroup(
    val seasonNumber: Int,
    val seasonLabel: String,
    val episodes: List<EpisodeData>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovieDetailContent(
    providerId: String,
    slug: String,
    detail: MovieDetail,
    providerDisplayName: String,
    watchHistory: HistoryEntity?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRefreshSources: () -> Unit,
    isRefreshing: Boolean,
    onPlayEpisode: (server: EpisodeServer, episodeIndex: Int, episode: EpisodeData, isDescending: Boolean) -> Unit,
    onMovieClick: ((providerId: String, slug: String) -> Unit)? = null,
    onSearchMovie: ((query: String) -> Unit)? = null,
    onPersonClick: ((personId: Long?, personName: String, profileUrl: String?) -> Unit)? = null,
    actor1Movies: List<MovieItem>,
    actor1Name: String?,
    actor2Movies: List<MovieItem>,
    actor2Name: String?,
    genreMovies: List<MovieItem>,
    genreName: String?,
    countryMovies: List<MovieItem>,
    countryName: String?,
    isEpisodeSortDescending: Boolean,
    onToggleEpisodeSort: () -> Unit,
    listState: LazyListState,
    isComic: Boolean = false,
    isNovel: Boolean = false,
    isLive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isReadingContent = isComic || isNovel
    val ctaIcon = if (isReadingContent) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.PlayArrow

    // 1. Phân giải danh sách máy chủ (servers) - Mặc định sử dụng server đầu tiên
    val currentServer = detail.episodes.firstOrNull()
        ?: EpisodeServer(serverName = providerDisplayName, episodes = emptyList())

    val allEpisodes = currentServer.episodes
    val isSeries = remember(detail.type, allEpisodes) {
        detail.type.equals("series", true) ||
            detail.type.equals("tv", true) ||
            detail.type.equals("tvshows", true) ||
            detail.type.equals("hoathinh", true) ||
            allEpisodes.size > 1 ||
            allEpisodes.any { (it.season ?: 0) > 0 }
    }

    // 2. Tự động bóc tách và phân nhóm các mùa (Seasons)
    val seasonGroups = remember(allEpisodes, isSeries) {
        if (!isSeries || allEpisodes.isEmpty()) {
            emptyList()
        } else {
            val hasExplicitSeasons = allEpisodes.any { (it.season ?: 0) > 0 }
            val map = if (hasExplicitSeasons) {
                allEpisodes.groupBy { it.season ?: 1 }
            } else {
                // Nhận diện regex từ tên tập: Mùa 1, Phần 2, S1, Season 1...
                val byName = allEpisodes.groupBy { ep ->
                    val match = Regex("""(?:mùa|phần|season|s)\s*(\d+)""", RegexOption.IGNORE_CASE).find(ep.name)
                    match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                }
                if (byName.keys.size > 1) byName else mapOf(1 to allEpisodes)
            }
            map.entries.sortedBy { it.key }.map { (sNum, eps) ->
                SeasonGroup(
                    seasonNumber = sNum,
                    seasonLabel = "Mùa $sNum",
                    episodes = eps
                )
            }
        }
    }

    var selectedSeasonNumber by rememberSaveable(detail.slug, seasonGroups.size) {
        mutableIntStateOf(seasonGroups.firstOrNull()?.seasonNumber ?: 1)
    }

    var episodeSearchQuery by rememberSaveable(detail.slug) { mutableStateOf("") }
    var highlightedEpisodeId by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // Đảm bảo selectedSeasonNumber luôn hợp lệ
    val activeSeasonGroup = seasonGroups.find { it.seasonNumber == selectedSeasonNumber }
        ?: seasonGroups.firstOrNull()

    val currentSeasonEpisodes = activeSeasonGroup?.episodes ?: allEpisodes
    val displayedEpisodes = remember(currentSeasonEpisodes, episodeSearchQuery, isEpisodeSortDescending) {
        val filtered = if (currentSeasonEpisodes.size <= 1 || episodeSearchQuery.isBlank()) {
            currentSeasonEpisodes
        } else {
            currentSeasonEpisodes.filterIndexed { index, ep ->
                ep.matchesEpisodeQuery(episodeSearchQuery, index)
            }
        }
        if (isEpisodeSortDescending) filtered.reversed() else filtered
    }

    // 3. Phân giải tập đang xem dở hoặc tập đầu tiên cho nút CTA Play chính
    val resumeEpisode = remember(allEpisodes, watchHistory) {
        if (watchHistory != null && !watchHistory.lastEpisodeName.isNullOrBlank()) {
            allEpisodes.find { it.id == watchHistory.lastEpisodeId || it.name == watchHistory.lastEpisodeName }
        } else null
    }
    val firstEpisode = displayedEpisodes.firstOrNull() ?: allEpisodes.firstOrNull()
    val primaryEpisode = resumeEpisode ?: firstEpisode

    // Phân cụm dải chương (50 hoặc 100 chương/nhóm) & chuyển chế độ Danh sách gọn / Lưới ô số cho Truyện & Tiểu thuyết
    var isChapterGridMode by rememberSaveable(detail.slug, isComic, isNovel) {
        mutableStateOf(isComic && !isNovel)
    }
    val chapterRangeStep = if (displayedEpisodes.size > 500) 100 else 50
    val useChapterRanges = isReadingContent && episodeSearchQuery.isBlank() && displayedEpisodes.size > 50
    val chapterRangeCount = remember(displayedEpisodes.size, chapterRangeStep, useChapterRanges) {
        if (!useChapterRanges) 1 else (displayedEpisodes.size + chapterRangeStep - 1) / chapterRangeStep
    }
    var selectedChapterRangeIndex by rememberSaveable(detail.slug, isEpisodeSortDescending) {
        mutableIntStateOf(0)
    }
    LaunchedEffect(detail.slug, resumeEpisode?.id, isEpisodeSortDescending, chapterRangeCount) {
        if (useChapterRanges && resumeEpisode != null) {
            val idxInDisplayed = displayedEpisodes.indexOfFirst { it.id == resumeEpisode.id }
            if (idxInDisplayed >= 0) {
                selectedChapterRangeIndex = (idxInDisplayed / chapterRangeStep).coerceIn(0, chapterRangeCount - 1)
            }
        } else if (selectedChapterRangeIndex >= chapterRangeCount) {
            selectedChapterRangeIndex = 0
        }
    }
    val visibleChapterEpisodes = remember(displayedEpisodes, useChapterRanges, selectedChapterRangeIndex, chapterRangeStep) {
        if (!useChapterRanges) {
            displayedEpisodes
        } else {
            val safeIdx = selectedChapterRangeIndex.coerceIn(0, (chapterRangeCount - 1).coerceAtLeast(0))
            val start = safeIdx * chapterRangeStep
            val end = (start + chapterRangeStep).coerceAtMost(displayedEpisodes.size)
            if (start < end) displayedEpisodes.subList(start, end) else displayedEpisodes
        }
    }

    // Hiệu ứng xoay icon Reload
    val rotationAnimatable = remember { androidx.compose.animation.core.Animatable(0f) }
    val rotationAngle by rotationAnimatable.asState()
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            while (true) {
                rotationAnimatable.animateTo(
                    targetValue = rotationAnimatable.value + 360f,
                    animationSpec = tween(850, easing = LinearEasing)
                )
            }
        } else if (rotationAnimatable.value > 0f) {
            val nextFull = kotlin.math.ceil(rotationAnimatable.value / 360f) * 360f
            rotationAnimatable.animateTo(
                targetValue = nextFull,
                animationSpec = tween(300, easing = FastOutSlowInEasing)
            )
            rotationAnimatable.snapTo(0f)
        }
    }

    val castList = remember(detail.castMembers, detail.actors) {
        if (detail.castMembers.isNotEmpty()) detail.castMembers
        else detail.actors.map { CastMember(name = it) }
    }

    val infoRows = remember(detail) {
        buildList {
            val relInfo = detail.year?.toString()
            if (!relInfo.isNullOrBlank()) {
                add(R.string.detail_info_release to relInfo)
            }
            if (!detail.duration.isNullOrBlank()) {
                add(R.string.detail_info_duration to detail.duration!!)
            }
            if (detail.countries.isNotEmpty()) {
                add(R.string.detail_info_country to detail.countries.joinToString(", "))
            }
            if (detail.genres.isNotEmpty()) {
                add(R.string.detail_info_genres to detail.genres.joinToString(" • "))
            }
            if (!detail.status.isNullOrBlank()) {
                add(R.string.detail_info_status to detail.status!!)
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
        // =========================================================================
        // =========================================================================
        // 1-3. HERO DETAIL SHOWCASE ĐỒNG BỘ HEROBANNER (CẢ NGANG & DỌC: BACKDROP + POSTER CARD 2:3 + THÔNG TIN + NÚT XEM PHIM)
        // =========================================================================
        item(key = "movie_hero") {
            val configuration = LocalConfiguration.current
            val backdropUrl = detail.backdropUrl?.takeIf { it.isNotBlank() } ?: detail.posterUrl
            val posterUrl = detail.posterUrl?.takeIf { it.isNotBlank() } ?: detail.backdropUrl
            val detailLogoUrl = detail.logoUrl?.trim()?.takeIf { it.isNotBlank() }
            var detailLogoFailed by remember(detail.slug, detailLogoUrl) { mutableStateOf(false) }

            val isResume = resumeEpisode != null
            val playText = if (isResume) {
                val pos = watchHistory?.positionMs ?: 0L
                val dur = watchHistory?.durationMs ?: 0L
                val percent = if (dur > 0L) ((pos.toFloat() / dur.toFloat()) * 100).toInt().coerceIn(0, 100) else 0

                if (isReadingContent) {
                    "${stringResource(R.string.detail_read_short)} • ${resumeEpisode!!.name}"
                } else if (isSeries) {
                    val sNum = resumeEpisode!!.season ?: 1
                    val epNum = resumeEpisode.number ?: 1
                    if (percent in 1..99) {
                        stringResource(R.string.detail_resume_episode, "M$sNum T$epNum ($percent%)")
                    } else {
                        stringResource(R.string.detail_resume_episode, "M$sNum T$epNum")
                    }
                } else {
                    if (percent in 1..99) {
                        stringResource(R.string.player_resume_continue, "$percent%")
                    } else if (pos > 0L) {
                        stringResource(R.string.player_resume_continue, formatTime(pos))
                    } else {
                        stringResource(R.string.home_continue_watching)
                    }
                }
            } else {
                stringResource(if (isReadingContent) R.string.detail_read_short else R.string.detail_watch_short)
            }

            val onPlayClick: () -> Unit = {
                val targetEp = primaryEpisode ?: allEpisodes.firstOrNull()
                if (targetEp != null) {
                    val epIdx = allEpisodes.indexOf(targetEp).coerceAtLeast(0)
                    onPlayEpisode(currentServer, epIdx, targetEp, isEpisodeSortDescending)
                }
            }

            val onShareClick: () -> Unit = {
                val shareLink = when {
                    !detail.tmdbId.isNullOrBlank() -> {
                        val tmdbType = if (detail.type.equals("series", ignoreCase = true) ||
                            detail.type.equals("tv", ignoreCase = true) ||
                            allEpisodes.size > 1
                        ) "tv" else "movie"
                        "https://www.themoviedb.org/$tmdbType/${detail.tmdbId!!.trim()}"
                    }
                    !detail.imdbId.isNullOrBlank() -> {
                        "https://www.imdb.com/title/${detail.imdbId!!.trim()}/"
                    }
                    else -> null
                }
                val shareBody = if (shareLink != null) {
                    "${detail.name}\n$shareLink"
                } else {
                    listOfNotNull(detail.name, detail.originName?.takeIf { it.isNotBlank() && !it.equals(detail.name, ignoreCase = true) })
                        .joinToString(" - ")
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, detail.name)
                    putExtra(Intent.EXTRA_TEXT, shareBody)
                }
                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.detail_share_stream_link)))
            }

            val isWide = viewportWidth > viewportHeight ||
                viewportWidth >= 600.dp ||
                configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val isCompactLandscape = isWide && viewportHeight < 460.dp
            val heroHeight = if (isWide) {
                (viewportHeight * 0.78f).coerceIn(250.dp, 680.dp)
            } else {
                (viewportWidth * 1.48f).coerceIn(500.dp, 640.dp)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .clipToBounds()
            ) {
                    // 1. Nền Backdrop full-bleed
                    if (!backdropUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = remember(backdropUrl) {
                                ImageRequest.Builder(context)
                                    .data(backdropUrl)
                                    .size(1280)
                                    .crossfade(true)
                                    .allowHardware(true)
                                    .build()
                            },
                            contentDescription = detail.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // 2. Lớp phủ Gradient đỉnh bảo vệ nút Back
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0xB3000000),
                                    0.6f to Color(0x44000000),
                                    1.0f to Color.Transparent
                                )
                            )
                    )

                    // 3. Lớp phủ Gradient ngang kiểu Nuvio bảo vệ chữ bên trái ở chế độ ngang
                    if (isWide) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to Color(0xE0000000),
                                        0.48f to Color(0x94000000),
                                        0.76f to Color(0x26000000),
                                        1.0f to Color.Transparent
                                    )
                                )
                        )
                    }

                    // 4. Lớp phủ Gradient đáy chuyển mượt vào màu nền tổng thể
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeight * 0.62f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.42f to MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                    0.80f to MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                    1.0f to MaterialTheme.colorScheme.background
                                )
                            )
                    )

                    if (isWide) {
                        // --- CHẾ ĐỘ NGANG: 2 CỘT ĐỒNG BỘ HEROBANNER (TRÁI: THÔNG TIN + NÚT XEM PHIM | PHẢI: CARD POSTER 2:3 NHỎ) ---
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(
                                    start = if (isCompactLandscape) 20.dp else 28.dp,
                                    end = if (isCompactLandscape) 20.dp else 28.dp,
                                    top = if (isCompactLandscape) 42.dp else 56.dp,
                                    bottom = if (isCompactLandscape) 10.dp else 18.dp
                                ),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactLandscape) 16.dp else 24.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Bottom,
                                horizontalAlignment = Alignment.Start
                            ) {
                                if (detailLogoUrl != null && !detailLogoFailed) {
                                    AsyncImage(
                                        model = detailLogoUrl,
                                        contentDescription = detail.name,
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.CenterStart,
                                        onError = { detailLogoFailed = true },
                                        modifier = Modifier
                                            .fillMaxWidth(0.65f)
                                            .heightIn(max = if (isCompactLandscape) 54.dp else 78.dp)
                                    )
                                } else {
                                    Text(
                                        text = detail.name,
                                        fontSize = if (isCompactLandscape) 22.sp else 28.sp,
                                        lineHeight = if (isCompactLandscape) 27.sp else 34.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (!detail.originName.isNullOrBlank() &&
                                    !detail.originName.equals(detail.name, ignoreCase = true) &&
                                    (detailLogoUrl == null || detailLogoFailed)
                                ) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = detail.originName!!,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (!detail.tagline.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "“${detail.tagline}”",
                                        fontSize = 12.5.sp,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.95f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (detail.genres.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = detail.genres.take(4).joinToString("  •  "),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.86f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.height(if (isCompactLandscape) 10.dp else 14.dp))

                                // Hàng nút Xem ngay gọn đẹp + 3 nút chức năng tròn ngay cùng hàng
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Button(
                                        onClick = onPlayClick,
                                        enabled = primaryEpisode != null || allEpisodes.isNotEmpty(),
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .widthIn(min = 160.dp, max = 260.dp)
                                            .height(if (isCompactLandscape) 42.dp else 46.dp)
                                            .tvFocusableItem(cornerRadius = 24.dp, focusedScale = 1.04f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = playText,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    DetailActionCircleButton(
                                        icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = stringResource(R.string.detail_btn_favorite),
                                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White,
                                        onClick = onToggleFavorite
                                    )
                                    DetailActionCircleButton(
                                        icon = Icons.Default.Refresh,
                                        contentDescription = stringResource(R.string.streams_reload),
                                        tint = if (isRefreshing) MaterialTheme.colorScheme.primary else Color.White,
                                        iconRotation = rotationAngle,
                                        onClick = onRefreshSources
                                    )
                                    DetailActionCircleButton(
                                        icon = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.detail_share_stream_link),
                                        tint = Color.White,
                                        onClick = onShareClick
                                    )
                                }
                            }

                            // Card Poster 2:3 nhỏ sắc nét bên phải đồng bộ HeroBanner
                            if (!posterUrl.isNullOrBlank()) {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
                                    modifier = Modifier
                                        .height((heroHeight * 0.56f).coerceIn(135.dp, 310.dp))
                                        .aspectRatio(2f / 3f)
                                        .border(
                                            width = 1.5.dp,
                                            brush = Brush.verticalGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.55f),
                                                    Color.White.copy(alpha = 0.15f)
                                                )
                                            ),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                ) {
                                    AsyncImage(
                                        model = remember(posterUrl) {
                                            ImageRequest.Builder(context)
                                                .data(posterUrl)
                                                .size(500, 750)
                                                .crossfade(true)
                                                .allowHardware(true)
                                                .build()
                                        },
                                        contentDescription = detail.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    } else {
                        // --- CHẾ ĐỘ DỌC: BACKDROP RỘNG PHÍA TRÊN + 2 CỘT ĐÁY (POSTER 2:3 BÊN TRÁI | THÔNG TIN & NÚT XEM BÊN PHẢI) ---
                        val portraitPosterHeight = (heroHeight * 0.40f).coerceIn(195.dp, 240.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                if (!posterUrl.isNullOrBlank()) {
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
                                        modifier = Modifier
                                            .height(portraitPosterHeight)
                                            .aspectRatio(2f / 3f)
                                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    ) {
                                        AsyncImage(
                                            model = remember(posterUrl) {
                                                ImageRequest.Builder(context)
                                                    .data(posterUrl)
                                                    .size(500, 750)
                                                    .crossfade(true)
                                                    .allowHardware(true)
                                                    .build()
                                            },
                                            contentDescription = detail.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (detailLogoUrl != null && !detailLogoFailed) {
                                        AsyncImage(
                                            model = detailLogoUrl,
                                            contentDescription = detail.name,
                                            contentScale = ContentScale.Fit,
                                            alignment = Alignment.Center,
                                            onError = { detailLogoFailed = true },
                                            modifier = Modifier
                                                .fillMaxWidth(0.92f)
                                                .heightIn(max = 54.dp)
                                        )
                                    } else {
                                        Text(
                                            text = detail.name,
                                            fontSize = 20.sp,
                                            lineHeight = 24.sp,
                                            fontWeight = FontWeight.Black,
                                            color = Color.White,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (!detail.originName.isNullOrBlank() &&
                                        !detail.originName.equals(detail.name, ignoreCase = true)
                                    ) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = detail.originName!!,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White.copy(alpha = 0.78f),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (!detail.tagline.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "“${detail.tagline}”",
                                            fontSize = 11.5.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (detail.genres.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = detail.genres.take(3).joinToString(" • "),
                                            fontSize = 11.5.sp,
                                            color = Color.White.copy(alpha = 0.82f),
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Button(
                                        onClick = onPlayClick,
                                        enabled = primaryEpisode != null || allEpisodes.isNotEmpty(),
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .tvFocusableItem(cornerRadius = 24.dp, focusedScale = 1.03f)
                                    ) {
                                        Icon(
                                            imageVector = ctaIcon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = playText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        DetailActionCircleButton(
                                            icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                            contentDescription = stringResource(R.string.detail_btn_favorite),
                                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White,
                                            onClick = onToggleFavorite
                                        )
                                        DetailActionCircleButton(
                                            icon = Icons.Default.Refresh,
                                            contentDescription = stringResource(R.string.streams_reload),
                                            tint = if (isRefreshing) MaterialTheme.colorScheme.primary else Color.White,
                                            iconRotation = rotationAngle,
                                            onClick = onRefreshSources
                                        )
                                        DetailActionCircleButton(
                                            icon = Icons.Default.Share,
                                            contentDescription = stringResource(R.string.detail_share_stream_link),
                                            tint = Color.White,
                                            onClick = onShareClick
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }

        // =========================================================================
        // 4. METADATA & RATINGS ROW (Năm • Độ tuổi • Rating IMDb ★ / TMDB)
        // =========================================================================
        item(key = "movie_meta_ratings") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Năm phát hành
                if (detail.year != null) {
                    Text(
                        text = "${detail.year}",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "•",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Phân loại / Chất lượng (TV-MA / 1080p / HD) - Ẩn badge HD mặc định đối với Truyện / Tiểu thuyết
                val qualityTag = detail.quality?.takeIf { it.isNotBlank() } ?: if (isReadingContent) null else "HD"
                if (qualityTag != null && !(isReadingContent && qualityTag.equals("HD", ignoreCase = true))) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = qualityTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Điểm đánh giá IMDb / TMDB dạng Badge vàng
                val rating = detail.rating
                if (rating != null && rating > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFF5C518).copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, Color(0xFFF5C518).copy(alpha = 0.4f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "IMDb",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFFF5C518)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f", rating),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Thời lượng (Duration) nếu có
                if (!detail.duration.isNullOrBlank()) {
                    Text(
                        text = "•",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = detail.duration!!,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // =========================================================================
        // 5. ĐẠO DIỄN & TÓM TẮT NỘI DUNG (OVERVIEW XEM THÊM / THU GỌN)
        // =========================================================================
        item(key = "movie_directors_overview") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                // Đạo diễn
                if (detail.directors.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.detail_director),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = detail.directors.joinToString(", "),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Biên kịch
                if (detail.writers.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.detail_writer),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = detail.writers.joinToString(", "),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Tóm tắt nội dung có Xem thêm / Thu gọn
                val synopsis = detail.description?.trim().orEmpty()
                if (synopsis.isNotBlank()) {
                    var isExpanded by remember { mutableStateOf(false) }
                    Column(modifier = Modifier.animateContentSize()) {
                        Text(
                            text = synopsis,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                            maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (synopsis.length > 140) {
                            Text(
                                text = if (isExpanded) "▲ ${stringResource(R.string.detail_read_less)}" else "▼ ${stringResource(R.string.detail_read_more)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { isExpanded = !isExpanded }
                                    .padding(top = 4.dp, bottom = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 6. DANH SÁCH DIỄN VIÊN (CAST SECTION - AVATAR TRÒN KÈM TÊN NHÂN VẬT)
        // =========================================================================
        if (castList.isNotEmpty()) {
            item(key = "movie_cast_section") {
                Column(modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                    Text(
                        text = stringResource(R.string.detail_actors),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(castList.take(16)) { cast ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(76.dp)
                                    .clickable {
                                        if (onPersonClick != null) {
                                            onPersonClick(cast.id, cast.name, cast.profileUrl)
                                        } else {
                                            onSearchMovie?.invoke(cast.name)
                                        }
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!cast.profileUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = remember(cast.profileUrl) {
                                                ImageRequest.Builder(context)
                                                    .data(cast.profileUrl)
                                                    .crossfade(true)
                                                    .build()
                                            },
                                            contentDescription = cast.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = cast.name.initials(),
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = cast.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                if (!cast.character.isNullOrBlank()) {
                                    Text(
                                        text = cast.character!!,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }


        // =========================================================================
        // 8. ĐÁY MÀN HÌNH: CÁC MÙA & DANH SÁCH CARD TẬP PHIM (NUVIO EPISODE CARDS)
        // =========================================================================
        if (allEpisodes.isNotEmpty()) {
            // Header Các Mùa (nếu là Series phim, không hiện cho Truyện / Live khi chỉ có 1 nhóm)
            if (isSeries && !isReadingContent && !isLive && seasonGroups.isNotEmpty()) {
                item(key = "movie_seasons_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.detail_seasons),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(seasonGroups) { sGroup ->
                                val isSelected = sGroup.seasonNumber == selectedSeasonNumber
                                Surface(
                                    onClick = {
                                        selectedSeasonNumber = sGroup.seasonNumber
                                        episodeSearchQuery = ""
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                    ),
                                    modifier = Modifier.tvFocusableItem(cornerRadius = 10.dp, focusedScale = 1.05f)
                                ) {
                                    Text(
                                        text = sGroup.seasonLabel,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Thanh điều hướng & tìm kiếm tập phim chuẩn Nuvio (chỉ hiển thị khi có nhiều hơn 1 tập)
            if (currentSeasonEpisodes.size > 1) {
                item(key = "movie_episodes_control_bar") {
                    val currentSortOrder = if (isEpisodeSortDescending) EpisodeSortOrder.LastToFirst else EpisodeSortOrder.FirstToLast
                    EpisodeNavigatorBar(
                        query = episodeSearchQuery,
                        onQueryChange = { episodeSearchQuery = it },
                        sortOrder = currentSortOrder,
                        onSortOrderChange = { newOrder ->
                            if (newOrder != currentSortOrder) {
                                onToggleEpisodeSort()
                            }
                        },
                        shownCount = displayedEpisodes.size,
                        totalCount = currentSeasonEpisodes.size,
                        seasonLabel = if (isReadingContent) {
                            stringResource(R.string.detail_chapter_list)
                        } else {
                            activeSeasonGroup?.seasonLabel ?: stringResource(R.string.detail_season_n, 1)
                        },
                        episodes = currentSeasonEpisodes,
                        isWatched = { ep ->
                            watchHistory?.let { h ->
                                h.lastEpisodeId == ep.id || h.lastEpisodeName == ep.name
                            } ?: false
                        },
                        upNextEpisodeId = resumeEpisode?.id ?: firstEpisode?.id,
                        isReadingContent = isReadingContent,
                        isGridMode = isChapterGridMode,
                        onToggleViewMode = if (isReadingContent) {
                            { isChapterGridMode = !isChapterGridMode }
                        } else null,
                        onGoToEpisode = { targetEp ->
                            coroutineScope.launch {
                                val epIndex = displayedEpisodes.indexOf(targetEp)
                                if (epIndex >= 0) {
                                    if (useChapterRanges) {
                                        selectedChapterRangeIndex = (epIndex / chapterRangeStep).coerceIn(0, chapterRangeCount - 1)
                                    }
                                    val localIdx = if (useChapterRanges) epIndex % chapterRangeStep else epIndex
                                    val gridCols = if (viewportWidth >= 600.dp) 5 else 3
                                    val scrollRowOffset = if (isReadingContent && isChapterGridMode) localIdx / gridCols else localIdx
                                    val baseIndex = 5 + (if (castList.isNotEmpty()) 1 else 0) +
                                        (if (isSeries && !isReadingContent && !isLive && seasonGroups.isNotEmpty()) 1 else 0) +
                                        (if (useChapterRanges) 1 else 0) + 1
                                    listState.animateScrollToItem((baseIndex + scrollRowOffset).coerceAtLeast(0))
                                    highlightedEpisodeId = targetEp.id
                                    kotlinx.coroutines.delay(1600L)
                                    if (highlightedEpisodeId == targetEp.id) highlightedEpisodeId = null
                                }
                            }
                        }
                    )
                }

                // Dải Pill Chips phân cụm chương (50 hoặc 100 chương/nhóm) cho Truyện / Tiểu thuyết dài
                if (useChapterRanges) {
                    item(key = "reading_chapter_range_chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(chapterRangeCount) { rangeIdx ->
                                val startIdx = rangeIdx * chapterRangeStep
                                val endIdx = ((rangeIdx + 1) * chapterRangeStep).coerceAtMost(displayedEpisodes.size) - 1
                                val totalSize = displayedEpisodes.size
                                val label = if (isEpisodeSortDescending) {
                                    "${totalSize - startIdx}–${totalSize - endIdx}"
                                } else {
                                    "${startIdx + 1}–${endIdx + 1}"
                                }
                                val isSelected = rangeIdx == selectedChapterRangeIndex
                                Surface(
                                    onClick = { selectedChapterRangeIndex = rangeIdx },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Giao diện khi tìm kiếm không có tập nào khớp
                if (displayedEpisodes.isEmpty() && episodeSearchQuery.isNotBlank()) {
                    item(key = "movie_episodes_empty_state") {
                        EpisodeNavigatorEmptyState(
                            query = episodeSearchQuery,
                            onClear = { episodeSearchQuery = "" }
                        )
                    }
                }
            }

            if (isReadingContent) {
                if (isChapterGridMode) {
                    val gridColumns = if (viewportWidth >= 600.dp) 5 else 3
                    val chapterRows = visibleChapterEpisodes.chunked(gridColumns)
                    itemsIndexed(
                        items = chapterRows,
                        key = { rowIdx, row -> "chapter_grid_row_${selectedChapterRangeIndex}_${rowIdx}_${row.firstOrNull()?.id}" }
                    ) { _, rowEpisodes ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowEpisodes.forEach { episode ->
                                val actualIndex = allEpisodes.indexOf(episode).coerceAtLeast(0)
                                val isCurrentPlaying = watchHistory?.lastEpisodeId == episode.id ||
                                    watchHistory?.lastEpisodeName == episode.name
                                val isHighlighted = highlightedEpisodeId == episode.id
                                CompactChapterGridCell(
                                    chapterNumber = actualIndex + 1,
                                    episode = episode,
                                    isCurrentReading = isCurrentPlaying,
                                    isHighlighted = isHighlighted,
                                    onClick = {
                                        onPlayEpisode(currentServer, actualIndex, episode, isEpisodeSortDescending)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(gridColumns - rowEpisodes.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = visibleChapterEpisodes,
                        key = { index, ep -> "chapter_list_${selectedChapterRangeIndex}_${ep.id}_${ep.slug}_$index" }
                    ) { _, episode ->
                        val actualIndex = allEpisodes.indexOf(episode).coerceAtLeast(0)
                        val isCurrentPlaying = watchHistory?.lastEpisodeId == episode.id ||
                            watchHistory?.lastEpisodeName == episode.name
                        val isHighlighted = highlightedEpisodeId == episode.id
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) {
                            CompactChapterListItem(
                                chapterNumber = actualIndex + 1,
                                episode = episode,
                                isCurrentReading = isCurrentPlaying,
                                isHighlighted = isHighlighted,
                                onClick = {
                                    onPlayEpisode(currentServer, actualIndex, episode, isEpisodeSortDescending)
                                }
                            )
                        }
                    }
                }
            } else {
                // Danh sách các Card Tập Phim chuẩn Nuvio
                itemsIndexed(
                    items = displayedEpisodes,
                    key = { index, ep -> "${currentServer.serverName}_${ep.id}_${ep.slug}_$index" }
                ) { displayIndex, episode ->
                    val actualIndex = allEpisodes.indexOf(episode).coerceAtLeast(0)
                    val isCurrentPlaying = watchHistory?.lastEpisodeId == episode.id ||
                        watchHistory?.lastEpisodeName == episode.name
                    val isHighlighted = highlightedEpisodeId == episode.id

                    val watchProgressRatio = remember(watchHistory, isCurrentPlaying) {
                        if (isCurrentPlaying && (watchHistory?.durationMs ?: 0L) > 0L) {
                            (watchHistory?.positionMs?.toFloat() ?: 0f) / (watchHistory?.durationMs?.toFloat() ?: 1f)
                        } else 0f
                    }

                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        MovieEpisodeCardItem(
                            detail = detail,
                            episode = episode,
                            seasonNumber = activeSeasonGroup?.seasonNumber ?: 1,
                            actualIndex = actualIndex,
                            isSeries = isSeries,
                            isCurrentPlaying = isCurrentPlaying,
                            isHighlighted = isHighlighted,
                            watchProgressRatio = watchProgressRatio,
                            onClick = {
                                onPlayEpisode(currentServer, actualIndex, episode, isEpisodeSortDescending)
                            }
                        )
                    }
                }
            }
        }

        // =========================================================================
        // 8.5. TRAILER & BẢNG THÔNG TIN CHI TIẾT (CHUẨN NUVIO)
        // =========================================================================
        if (!detail.trailerUrl.isNullOrBlank()) {
            item(key = "movie_trailer_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.detail_trailer),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    val youtubeVideoId = remember(detail.trailerUrl) {
                        detail.trailerUrl?.let { url ->
                            Regex("""(?:v=|youtu\.be/|embed/)([a-zA-Z0-9_-]{11})""").find(url)?.groupValues?.get(1)
                        }
                    }
                    val trailerThumbnail = remember(youtubeVideoId, detail.backdropUrl, detail.posterUrl) {
                        if (youtubeVideoId != null) {
                            "https://img.youtube.com/vi/$youtubeVideoId/hqdefault.jpg"
                        } else {
                            detail.backdropUrl ?: detail.posterUrl
                        }
                    }

                    Surface(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(detail.trailerUrl))
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                        modifier = Modifier
                            .width(200.dp)
                            .height(116.dp)
                            .tvFocusableItem(cornerRadius = 12.dp, focusedScale = 1.03f)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (trailerThumbnail != null) {
                                AsyncImage(
                                    model = remember(trailerThumbnail) {
                                        ImageRequest.Builder(context)
                                            .data(trailerThumbnail)
                                            .crossfade(true)
                                            .build()
                                    },
                                    contentDescription = stringResource(R.string.detail_trailer),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(topStart = 4.dp, bottomEnd = 4.dp),
                                color = Color.Black.copy(alpha = 0.75f),
                                modifier = Modifier.align(Alignment.BottomStart)
                            ) {
                                Text(
                                    text = stringResource(R.string.detail_trailer),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bảng "Thông tin" chi tiết (Release info, duration, country, genres, status...)
        if (infoRows.isNotEmpty() && (!detail.tmdbId.isNullOrBlank() || !isSeries)) {
            item(key = "movie_additional_info_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.detail_info_section_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    infoRows.forEachIndexed { index, (labelRes, value) ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = value,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 16.dp),
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.End,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index < infoRows.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(0.6.dp)
                                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                )
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 9. DƯỚI CÙNG: PHIM TƯƠNG TỰ & DIỄN VIÊN ĐỀ XUẤT TỪ TMDB (4 ROWS)
        // =========================================================================
        if (actor1Movies.isNotEmpty() && !actor1Name.isNullOrBlank()) {
            item(key = "movie_rec_actor1") {
                Spacer(modifier = Modifier.height(16.dp))
                MovieSectionRow(
                    title = "Phim của $actor1Name",
                    movies = actor1Movies,
                    onMovieClick = onMovieClick
                )
            }
        }

        if (actor2Movies.isNotEmpty() && !actor2Name.isNullOrBlank()) {
            item(key = "movie_rec_actor2") {
                Spacer(modifier = Modifier.height(12.dp))
                MovieSectionRow(
                    title = "Phim của $actor2Name",
                    movies = actor2Movies,
                    onMovieClick = onMovieClick
                )
            }
        }

        if (genreMovies.isNotEmpty() && !genreName.isNullOrBlank()) {
            item(key = "movie_rec_genre") {
                Spacer(modifier = Modifier.height(12.dp))
                MovieSectionRow(
                    title = "Phim thể loại $genreName",
                    movies = genreMovies,
                    onMovieClick = onMovieClick
                )
            }
        }

        if (countryMovies.isNotEmpty() && !countryName.isNullOrBlank()) {
            item(key = "movie_rec_country") {
                Spacer(modifier = Modifier.height(12.dp))
                MovieSectionRow(
                    title = "Phim $countryName nổi bật",
                    movies = countryMovies,
                    onMovieClick = onMovieClick
                )
            }
        }
        }
    }
}

@Composable
private fun MovieEpisodeCardItem(
    detail: MovieDetail,
    episode: EpisodeData,
    seasonNumber: Int,
    actualIndex: Int,
    isSeries: Boolean,
    isCurrentPlaying: Boolean,
    isHighlighted: Boolean = false,
    watchProgressRatio: Float,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val hasTmdbId = !detail.tmdbId.isNullOrBlank()
    val sNum = episode.season ?: seasonNumber
    val epNum = episode.number ?: (actualIndex + 1)
    val badgeCode = if (isSeries) "M$sNum T$epNum" else "T$epNum"

    // Hàng 1: Tiêu đề
    // - Phim Bộ: Số tập - Tiêu đề tập (Nếu có TMDB ID) hoặc Số tập - Tên Phim (Nếu không có TMDB)
    // - Phim Lẻ: Giữ yêu cầu như phim bộ
    val cardTitle = remember(detail.name, episode.name, isSeries, episode.number, actualIndex, hasTmdbId) {
        val rawClean = episode.name.trim().replace(Regex("^(Tập\\s*)+", RegexOption.IGNORE_CASE), "Tập ").trim()
        if (isSeries) {
            if (hasTmdbId) {
                val cleanEpName = if (rawClean.isBlank() || rawClean.equals("phim lẻ", ignoreCase = true) || rawClean.equals("full", ignoreCase = true)) {
                    "Tập $epNum"
                } else if (!rawClean.startsWith("tập", ignoreCase = true) && !rawClean.startsWith("t", ignoreCase = true) && rawClean.toIntOrNull() != null) {
                    "Tập $rawClean"
                } else {
                    rawClean
                }
                if (cleanEpName.startsWith("tập", ignoreCase = true) || cleanEpName.startsWith("t$epNum", ignoreCase = true)) {
                    cleanEpName.replace(Regex("^(Tập\\s*)+", RegexOption.IGNORE_CASE), "Tập ")
                } else {
                    "Tập $epNum - $cleanEpName"
                }
            } else {
                if (rawClean.startsWith("tập", ignoreCase = true)) {
                    rawClean
                } else {
                    "Tập $epNum - ${detail.name}"
                }
            }
        } else {
            if (hasTmdbId && rawClean.isNotBlank() && !rawClean.equals("phim lẻ", ignoreCase = true) && !rawClean.equals("full", ignoreCase = true)) {
                rawClean.replace(Regex("^(Tập\\s*)+", RegexOption.IGNORE_CASE), "Tập ")
            } else {
                detail.name
            }
        }
    }

    // Hàng 2: Ngày tháng phát hành - Điểm TMDB
    val releaseDateStr = episode.releaseDate?.takeIf { it.isNotBlank() }
        ?: if (!isSeries) detail.year?.toString() else null
    val formattedDate = remember(releaseDateStr) {
        formatReleaseDateForDisplay(releaseDateStr)
    }
    val epRating = episode.rating?.takeIf { it > 0.0 }
        ?: if (!isSeries) detail.rating?.takeIf { it > 0.0 } else null

    // Hàng 3: Nội dung tóm tắt của tập phim (Nếu có TMDB ID)
    val epOverview = episode.overview?.trim()?.takeIf { it.isNotBlank() }
        ?: if (!isSeries) detail.description?.trim()?.takeIf { it.isNotBlank() } else null

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                else if (isCurrentPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            if (isHighlighted) 2.dp else 1.dp,
            if (isHighlighted) MaterialTheme.colorScheme.primary
            else if (isCurrentPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp)
            .tvFocusableItem(cornerRadius = 12.dp, focusedScale = 1.02f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail 16:9 với góc bo tròn
            val imageUrl = episode.thumbnail ?: detail.backdropUrl ?: detail.posterUrl
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = remember(imageUrl) {
                        ImageRequest.Builder(context)
                            .data(imageUrl)
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Lớp phủ tối nhẹ tăng độ tương phản
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.22f))
                )

                // Badge Mùa & Tập (M1 T1) ở góc trên bên trái
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .padding(5.dp)
                        .align(Alignment.TopStart)
                ) {
                    Text(
                        text = badgeCode,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 2.dp)
                    )
                }

                // Nếu đang phát, hiện icon Play ở giữa
                if (isCurrentPlaying) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Thanh tiến độ xem ở đáy thumbnail
                if (watchProgressRatio > 0f) {
                    LinearProgressIndicator(
                        progress = { watchProgressRatio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Cột thông tin 3 hàng bên phải
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                // Hàng 1: Tiêu đề tập
                Text(
                    text = cardTitle,
                    fontSize = 14.5.sp,
                    fontWeight = if (isCurrentPlaying) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrentPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Hàng 2: Ngày phát hành & Điểm TMDB
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!formattedDate.isNullOrBlank()) {
                        Text(
                            text = formattedDate,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (epRating != null) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF00B4D8).copy(alpha = 0.18f),
                            border = BorderStroke(0.6.dp, Color(0xFF00B4D8).copy(alpha = 0.65f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.5.dp)
                            ) {
                                Text(
                                    text = "TMDB",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF00B4D8)
                                )
                                Spacer(modifier = Modifier.width(3.5.dp))
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f", epRating),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF00B4D8)
                                )
                            }
                        }
                    }

                    if (detail.quality != null && formattedDate == null) {
                        Text(
                            text = detail.quality ?: "HD",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isCurrentPlaying) {
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.detail_status_watching),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Hàng 3: Nội dung tóm tắt của tập phim (Nếu có TMDB ID)
                if (hasTmdbId && !epOverview.isNullOrBlank()) {
                    Text(
                        text = epOverview,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun formatReleaseDateForDisplay(dateStr: String?): String? {
    if (dateStr.isNullOrBlank()) return null
    val raw = dateStr.trim()
    val match = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})""").find(raw)
    if (match != null) {
        val (y, m, d) = match.destructured
        val day = d.toIntOrNull() ?: d
        val month = m.toIntOrNull() ?: m
        return "$day Tháng $month, $y"
    }
    val yearMatch = Regex("""^(\d{4})""").find(raw)
    return yearMatch?.value ?: raw
}

private fun String.initials(): String {
    val parts = trim().split(" ").filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts.first().first().uppercaseChar()}${parts.last().first().uppercaseChar()}"
        parts.size == 1 -> parts.first().take(2).uppercase()
        else -> ""
    }
}

@Composable
private fun MovieSectionRow(
    title: String,
    movies: List<MovieItem>,
    onMovieClick: ((providerId: String, slug: String) -> Unit)?
) {
    if (movies.isEmpty()) return

    val uniqueMovies = remember(movies) {
        movies.distinctBy { it.tmdbId ?: it.slug }
    }

    Column {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(
                items = uniqueMovies,
                key = { index, movie -> "${movie.tmdbId ?: movie.slug}_$index" }
            ) { _, movie ->
                MovieCard(
                    movie = movie,
                    onClick = {
                        onMovieClick?.invoke("tmdb", movie.slug)
                    },
                    modifier = Modifier.width(115.dp)
                )
            }
        }
    }
}


@Composable
private fun DetailActionCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    iconRotation: Float = 0f,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = Modifier
            .size(44.dp)
            .tvFocusableItem(cornerRadius = 22.dp, focusedScale = 1.08f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(iconRotation)
            )
        }
    }
}

@Composable
private fun CompactChapterListItem(
    chapterNumber: Int,
    episode: EpisodeData,
    isCurrentReading: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit
) {
    val active = isCurrentReading || isHighlighted
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
        },
        border = BorderStroke(
            width = if (active) 1.2.dp else 0.75.dp,
            color = if (active) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableItem(cornerRadius = 10.dp, focusedScale = 1.02f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            ) {
                Text(
                    text = "#$chapterNumber",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }

            Text(
                text = episode.name.trim().ifBlank { "Chương $chapterNumber" },
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (isCurrentReading) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = stringResource(R.string.chapter_reading_badge),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactChapterGridCell(
    chapterNumber: Int,
    episode: EpisodeData,
    isCurrentReading: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = isCurrentReading || isHighlighted
    val shortLabel = remember(episode.name, chapterNumber) {
        val raw = episode.name.trim()
        val match = Regex("""(?:chương|chap(?:ter)?|tập|c\.?)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(raw)
        if (match != null) "Ch. ${match.groupValues[1]}" else "Ch. $chapterNumber"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (active) 1.2.dp else 0.75.dp,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
            }
        ),
        modifier = modifier
            .height(42.dp)
            .tvFocusableItem(cornerRadius = 10.dp, focusedScale = 1.04f)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = shortLabel,
                fontSize = 12.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
