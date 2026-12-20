package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    container: JkhxAppContainer,
    providerId: String,
    slug: String,
    initialName: String,
    initialThumb: String?,
    onBack: () -> Unit,
    onSelectEpisode: (MovieDetail, EpisodeServer, EpisodeData) -> Unit,
    onPersonClick: ((personId: Long?, personName: String, profileUrl: String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()
    val pluginManager = container.pluginManager

    val contentId = "$providerId:$slug"
    val favFlow = remember(container.database, contentId) {
        container.database?.favoriteDao()?.isFavorite(contentId)
    }
    val isFavorite by (favFlow?.collectAsState(initial = false) ?: remember { mutableStateOf(false) })

    val referer = remember(providerId) {
        val record = pluginManager.getInstalledRecords().firstOrNull { it.manifest.id == providerId }
        record?.customDomain ?: record?.manifest?.defaultDomain
    }
    val isReadingContent = remember(providerId) {
        pluginManager.isComicProvider(providerId) || pluginManager.isNovelProvider(providerId)
    }

    var detail by remember { mutableStateOf<MovieDetail?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedServerIdx by remember { mutableStateOf(0) }
    var reversedEpisodes by remember { mutableStateOf(false) }
    var expandedSynopsis by remember { mutableStateOf(false) }
    var chapterGridMode by remember(providerId, slug) {
        mutableStateOf(pluginManager.isComicProvider(providerId) && !pluginManager.isNovelProvider(providerId))
    }
    var selectedChapterRangeIdx by remember(providerId, slug, reversedEpisodes, selectedServerIdx) {
        mutableStateOf(0)
    }

    fun loadDetail(forceRefresh: Boolean = false) {
        scope.launch {
            fun enrichIfNeeded(base: MovieDetail) {
                val shouldEnrichTmdb = !isReadingContent &&
                    !pluginManager.isLiveProvider(providerId) &&
                    !pluginManager.isAdultProvider(providerId) &&
                    base.type != "comic" &&
                    base.type != "novel" &&
                    container.getTmdbApiKey().isNotBlank()
                if (!shouldEnrichTmdb) return
                scope.launch {
                    runCatching { container.tmdbRepository.enrichMovieDetail(base) }
                        .onSuccess { enriched ->
                            detail = enriched
                            container.putCachedMovieDetail(contentId, enriched)
                            JkhxLogger.info("TMDB", "Enriched '${enriched.name}' (tmdbId=${enriched.tmdbId}, cast=${enriched.castMembers.size})")
                        }
                        .onFailure { err ->
                            JkhxLogger.warn("TMDB", "Enrich failed: ${err.message}")
                        }
                }
            }

            if (!forceRefresh) {
                container.getCachedMovieDetail(contentId)?.let { cached ->
                    detail = cached
                    errorMsg = null
                    isLoading = false
                    if (cached.tmdbId.isNullOrBlank()) {
                        enrichIfNeeded(cached)
                    }
                    return@launch
                }
            }

            isLoading = true
            errorMsg = null
            runCatching {
                val plugin = pluginManager.getPlugin(providerId)
                    ?: error("Plugin $providerId not loaded")
                plugin.getDetail(slug)
            }.onSuccess { loaded ->
                detail = loaded
                selectedServerIdx = 0
                container.putCachedMovieDetail(contentId, loaded)
                enrichIfNeeded(loaded)
            }.onFailure { err ->
                JkhxLogger.warn("App", "Detail load error: ${err.message}")
                errorMsg = err.message
            }
            isLoading = false
        }
    }

    LaunchedEffect(providerId, slug) {
        loadDetail(forceRefresh = false)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space8, vertical = dimens.space4),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
            }
            Text(
                text = detail?.name ?: initialName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    scope.launch {
                        val dao = container.database?.favoriteDao() ?: return@launch
                        if (isFavorite) {
                            dao.delete(contentId)
                        } else {
                            dao.insert(
                                FavoriteEntity(
                                    id = contentId,
                                    providerId = providerId,
                                    movieSlug = slug,
                                    movieName = detail?.name ?: initialName,
                                    thumbUrl = detail?.posterUrl ?: detail?.thumbUrl ?: initialThumb
                                )
                            )
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) strings.favorited else strings.favorite,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                )
            }
            IconButton(onClick = { loadDetail(forceRefresh = true) }, enabled = !isLoading) {
                Icon(Icons.Default.Refresh, contentDescription = strings.reload)
            }
        }

        if (isLoading && detail == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (detail == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = dimens.space24),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    title = strings.errorPrefix,
                    subtitle = errorMsg ?: strings.noFeedSubtitle,
                    actionLabel = strings.reload,
                    onAction = { loadDetail() }
                )
            }
        } else {
            val d = detail!!
            val servers = d.episodes
            val currentServer = servers.getOrNull(selectedServerIdx)
            val episodeList = remember(currentServer, reversedEpisodes) {
                val base = currentServer?.episodes.orEmpty()
                if (reversedEpisodes) base.asReversed() else base
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = dimens.space24),
                verticalArrangement = Arrangement.spacedBy(dimens.space14)
            ) {
                // Hero Detail Showcase đồng bộ HeroBanner (cả Ngang & Dọc: Backdrop + Card Poster 2:3 + ClearLogo + Thông tin + Nút Xem Phim)
                item {
                    val backdrop = d.backdropUrl?.takeIf { it.isNotBlank() }
                        ?: d.posterUrl?.takeIf { it.isNotBlank() }
                        ?: d.thumbUrl
                        ?: initialThumb
                    val posterUrl = d.posterUrl?.takeIf { it.isNotBlank() }
                        ?: d.thumbUrl?.takeIf { it.isNotBlank() }
                        ?: initialThumb
                    val firstEp = currentServer?.episodes?.firstOrNull()
                    val ctaIcon = if (isReadingContent || d.type == "comic" || d.type == "novel") {
                        Icons.Default.MenuBook
                    } else {
                        Icons.Default.PlayArrow
                    }
                    val ctaLabel = if (isReadingContent || d.type == "comic" || d.type == "novel") {
                        strings.readNow
                    } else {
                        strings.watchNow
                    }
                    val meta = listOfNotNull(
                        d.year?.takeIf { it > 0 }?.toString(),
                        d.quality?.takeIf { it.isNotBlank() },
                        d.currentEpisode?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isWide = maxWidth >= 600.dp
                        val heroHeight = if (isWide) {
                            (maxWidth * 0.42f).coerceIn(320.dp, 500.dp)
                        } else {
                            (maxWidth * 1.38f).coerceIn(440.dp, 560.dp)
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(heroHeight)
                        ) {
                            JkhxAsyncImage(
                                url = backdrop,
                                contentDescription = d.name,
                                modifier = Modifier.fillMaxSize(),
                                referer = referer
                            )
                            if (isWide) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.0f to Color.Black.copy(alpha = 0.85f),
                                                0.48f to Color.Black.copy(alpha = 0.54f),
                                                0.76f to Color.Black.copy(alpha = 0.16f),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Black.copy(alpha = 0.35f),
                                            0.50f to MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                                            1.0f to MaterialTheme.colorScheme.background
                                        )
                                    )
                            )

                            if (isWide) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = dimens.space24, end = dimens.space24, top = dimens.space20, bottom = dimens.space16),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(dimens.space20)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(dimens.space6)
                                    ) {
                                        com.jkhx.player.shared.ui.components.JkhxLogoOrFallback(
                                            logoUrl = d.logoUrl,
                                            contentDescription = d.name,
                                            alignment = Alignment.CenterStart,
                                            modifier = Modifier
                                                .fillMaxWidth(0.66f)
                                                .heightIn(max = 72.dp),
                                            fallback = {
                                                Text(
                                                    text = d.name,
                                                    style = MaterialTheme.typography.headlineMedium,
                                                    fontWeight = FontWeight.Black,
                                                    color = Color.White,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                        d.originName?.takeIf { it.isNotBlank() && !it.equals(d.name, ignoreCase = true) }?.let {
                                            Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f))
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                                        ) {
                                            d.rating?.takeIf { it > 0.0 }?.let { r ->
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Default.Star, contentDescription = null, tint = semantic.ratingStar, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Text(
                                                        ((r * 10).toInt() / 10.0).toString(),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = semantic.ratingStar
                                                    )
                                                }
                                            }
                                            if (meta.isNotBlank()) {
                                                Text(meta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.82f))
                                            }
                                        }
                                        if (currentServer != null && firstEp != null) {
                                            Spacer(modifier = Modifier.height(dimens.space6))
                                            Button(
                                                onClick = { onSelectEpisode(d, currentServer, firstEp) },
                                                shape = RoundedCornerShape(24.dp),
                                                modifier = Modifier
                                                    .widthIn(min = 180.dp, max = 250.dp)
                                                    .height(dimens.buttonHeightMedium)
                                            ) {
                                                Icon(imageVector = ctaIcon, contentDescription = null)
                                                Spacer(modifier = Modifier.width(dimens.space8))
                                                Text(ctaLabel, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }

                                    if (!posterUrl.isNullOrBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .height((heroHeight * 0.62f).coerceIn(180.dp, 300.dp))
                                                .aspectRatio(2f / 3f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                        ) {
                                            JkhxAsyncImage(
                                                url = posterUrl,
                                                contentDescription = d.name,
                                                referer = referer,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            } else {
                                val portraitPosterHeight = (heroHeight * 0.40f).coerceIn(185.dp, 225.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = dimens.space16, vertical = dimens.space12)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.BottomCenter),
                                        horizontalArrangement = Arrangement.spacedBy(dimens.space12),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        if (!posterUrl.isNullOrBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .height(portraitPosterHeight)
                                                    .aspectRatio(2f / 3f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                            ) {
                                                JkhxAsyncImage(
                                                    url = posterUrl,
                                                    contentDescription = d.name,
                                                    referer = referer,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(dimens.space4)
                                        ) {
                                            com.jkhx.player.shared.ui.components.JkhxLogoOrFallback(
                                                logoUrl = d.logoUrl,
                                                contentDescription = d.name,
                                                alignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth(0.92f)
                                                    .heightIn(max = 52.dp),
                                                fallback = {
                                                    Text(
                                                        text = d.name,
                                                        style = MaterialTheme.typography.titleLarge,
                                                        fontWeight = FontWeight.Black,
                                                        color = Color.White,
                                                        textAlign = TextAlign.Center,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            )
                                            d.originName?.takeIf { it.isNotBlank() && !it.equals(d.name, ignoreCase = true) }?.let {
                                                Text(
                                                    text = it,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color.White.copy(alpha = 0.78f),
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                                            ) {
                                                d.rating?.takeIf { it > 0.0 }?.let { r ->
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Default.Star, contentDescription = null, tint = semantic.ratingStar, modifier = Modifier.size(14.dp))
                                                        Spacer(modifier = Modifier.width(2.dp))
                                                        Text(
                                                            ((r * 10).toInt() / 10.0).toString(),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = semantic.ratingStar
                                                        )
                                                    }
                                                }
                                                if (meta.isNotBlank()) {
                                                    Text(
                                                        meta,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = Color.White.copy(alpha = 0.82f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            if (currentServer != null && firstEp != null) {
                                                Spacer(modifier = Modifier.height(dimens.space6))
                                                Button(
                                                    onClick = { onSelectEpisode(d, currentServer, firstEp) },
                                                    shape = RoundedCornerShape(24.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(dimens.buttonHeightMedium)
                                                ) {
                                                    Icon(imageVector = ctaIcon, contentDescription = null)
                                                    Spacer(modifier = Modifier.width(dimens.space6))
                                                    Text(ctaLabel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Genres
                if (d.genres.isNotEmpty()) {
                    item {
                        FlowRow(
                            modifier = Modifier.padding(horizontal = dimens.space16),
                            horizontalArrangement = Arrangement.spacedBy(dimens.space6),
                            verticalArrangement = Arrangement.spacedBy(dimens.space4)
                        ) {
                            d.genres.forEach { genre ->
                                AssistChip(onClick = {}, label = { Text(genre) })
                            }
                        }
                    }
                }

                // Synopsis
                d.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = dimens.space16),
                            verticalArrangement = Arrangement.spacedBy(dimens.space4)
                        ) {
                            Text(strings.synopsis, style = MaterialTheme.typography.titleMedium)
                            val cleanDesc = desc.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                            Text(
                                text = cleanDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.subText,
                                maxLines = if (expandedSynopsis) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (cleanDesc.length > 160) {
                                TextButton(
                                    onClick = { expandedSynopsis = !expandedSynopsis },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(if (expandedSynopsis) strings.showLess else strings.showMore)
                                }
                            }
                        }
                    }
                }

                // Cast (from TMDB or plugin)
                if (d.castMembers.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(dimens.space8)) {
                            Text(
                                text = strings.castLabel,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = dimens.space16)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = dimens.space16),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(d.castMembers.take(20)) { member ->
                                    Column(
                                        modifier = Modifier
                                            .width(74.dp)
                                            .clip(ShapeTokens.Card)
                                            .clickable {
                                                onPersonClick?.invoke(member.id, member.name, member.profileUrl)
                                            },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(60.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!member.profileUrl.isNullOrBlank()) {
                                                JkhxAsyncImage(
                                                    url = member.profileUrl,
                                                    contentDescription = member.name,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Person,
                                                    contentDescription = null,
                                                    tint = semantic.subText
                                                )
                                            }
                                        }
                                        Text(
                                            text = member.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        member.character?.takeIf { it.isNotBlank() }?.let { role ->
                                            Text(
                                                text = role,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.subText,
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

                // Servers & Episodes / Chapters
                item {
                    val isReadingDetail = isReadingContent || d.type == "comic" || d.type == "novel"
                    val chapterStep = if (episodeList.size > 500) 100 else 50
                    val useRanges = isReadingDetail && episodeList.size > 50
                    val rangeCount = if (useRanges) (episodeList.size + chapterStep - 1) / chapterStep else 1
                    val safeRangeIdx = selectedChapterRangeIdx.coerceIn(0, (rangeCount - 1).coerceAtLeast(0))
                    val displayedEpisodeList = if (useRanges) {
                        val start = safeRangeIdx * chapterStep
                        val end = (start + chapterStep).coerceAtMost(episodeList.size)
                        if (start < end) episodeList.subList(start, end) else episodeList
                    } else {
                        episodeList
                    }

                    Column(
                        modifier = Modifier.padding(horizontal = dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space8)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isReadingDetail) "${strings.chaptersSection} (${episodeList.size})" else strings.episodesSection,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isReadingDetail && episodeList.size > 1) {
                                    IconButton(onClick = { chapterGridMode = !chapterGridMode }) {
                                        Icon(
                                            imageVector = if (chapterGridMode) Icons.AutoMirrored.Filled.FormatListBulleted else Icons.Default.GridView,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (episodeList.size > 1) {
                                    TextButton(onClick = { reversedEpisodes = !reversedEpisodes }) {
                                        Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.reverseOrder)
                                    }
                                }
                            }
                        }

                        if (servers.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(dimens.space8)) {
                                items(servers.indices.toList()) { idx ->
                                    FilterChip(
                                        selected = idx == selectedServerIdx,
                                        onClick = { selectedServerIdx = idx },
                                        label = { Text(servers[idx].serverName) }
                                    )
                                }
                            }
                        }

                        if (useRanges) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(dimens.space8)) {
                                items(rangeCount) { rIdx ->
                                    val startIdx = rIdx * chapterStep
                                    val endIdx = ((rIdx + 1) * chapterStep).coerceAtMost(episodeList.size) - 1
                                    val label = if (reversedEpisodes) {
                                        "${episodeList.size - startIdx}–${episodeList.size - endIdx}"
                                    } else {
                                        "${startIdx + 1}–${endIdx + 1}"
                                    }
                                    FilterChip(
                                        selected = rIdx == safeRangeIdx,
                                        onClick = { selectedChapterRangeIdx = rIdx },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        if (episodeList.isEmpty()) {
                            Text(strings.noEpisodes, style = MaterialTheme.typography.bodyMedium, color = semantic.subText)
                        } else if (isReadingDetail && !chapterGridMode) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                displayedEpisodeList.forEachIndexed { localIdx, ep ->
                                    val chNum = if (reversedEpisodes) {
                                        episodeList.size - (safeRangeIdx * chapterStep + localIdx)
                                    } else {
                                        safeRangeIdx * chapterStep + localIdx + 1
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                currentServer?.let { srv -> onSelectEpisode(d, srv, ep) }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "#$chNum",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = ep.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                                verticalArrangement = Arrangement.spacedBy(dimens.space8)
                            ) {
                                displayedEpisodeList.forEachIndexed { localIdx, ep ->
                                    val label = if (isReadingDetail) {
                                        val chNum = if (reversedEpisodes) {
                                            episodeList.size - (safeRangeIdx * chapterStep + localIdx)
                                        } else {
                                            safeRangeIdx * chapterStep + localIdx + 1
                                        }
                                        val match = Regex("""(?:chương|chap(?:ter)?|tập|c\.?)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE).find(ep.name)
                                        if (match != null) "Ch. ${match.groupValues[1]}" else "Ch. $chNum"
                                    } else {
                                        ep.name
                                    }
                                    Surface(
                                        shape = ShapeTokens.Chip,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .clip(ShapeTokens.Chip)
                                            .clickable {
                                                currentServer?.let { srv -> onSelectEpisode(d, srv, ep) }
                                            }
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = dimens.space12, vertical = dimens.space8)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
