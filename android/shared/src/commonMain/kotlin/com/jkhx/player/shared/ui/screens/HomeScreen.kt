package com.jkhx.player.shared.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.HomeSection
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.components.SectionHeader
import com.jkhx.player.shared.ui.components.SharedProviderSelectorModal
import com.jkhx.player.shared.ui.components.SkeletonRow
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    container: JkhxAppContainer,
    onOpenPluginsTab: () -> Unit,
    onOpenDetail: (providerId: String, slug: String, name: String, thumbUrl: String?) -> Unit,
    onOpenMovieList: (providerId: String, title: String, type: String?, slug: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()
    val pluginManager = container.pluginManager

    val showAdult by container.showAdult.collectAsState()
    val selectedProviderId by container.selectedProviderId.collectAsState()
    val pluginsCounter by pluginManager.pluginsUpdateCounter.collectAsState()

    val historyFlow = remember(container.database) {
        container.database?.historyDao()?.getAllHistory()
    }
    val historyList by (historyFlow?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })

    var sections by remember { mutableStateOf<List<HomeSection>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSourceSelector by remember { mutableStateOf(false) }

    val availableProviders = remember(pluginsCounter, showAdult) {
        pluginManager.getInstalledRecords().filter { record ->
            record.isEnabled &&
                (!record.manifest.isStremioAddon || record.manifest.hasCatalogs) &&
                (showAdult || (!record.manifest.isAdult && !pluginManager.isAdultProvider(record.manifest.id)))
        }
    }

    fun loadHomeFeed() {
        scope.launch {
            isLoading = true
            errorMessage = null
            val collected = mutableListOf<HomeSection>()
            runCatching {
                val targetId = selectedProviderId
                if (targetId.isNullOrBlank()) {
                    pluginManager.getHomeFeed().collect { sec ->
                        val filteredItems = if (showAdult) sec.items else sec.items.filter { item ->
                            val pid = item.providerId.orEmpty()
                            pid.isBlank() || !pluginManager.isAdultProvider(pid)
                        }
                        if (filteredItems.isNotEmpty()) {
                            collected.add(sec.copy(items = filteredItems))
                            sections = collected.toList()
                        }
                    }
                } else {
                    val plugin = pluginManager.getPlugin(targetId)
                    if (plugin != null) {
                        val home = plugin.getHome()
                        home.sections.forEach { sec ->
                            val mapped = sec.copy(items = sec.items.map {
                                if (it.providerId.isNullOrBlank()) it.copy(providerId = plugin.id) else it
                            })
                            if (mapped.items.isNotEmpty()) collected.add(mapped)
                        }
                    }
                    sections = collected.toList()
                }
            }.onFailure { err ->
                JkhxLogger.warn("App", "Home feed error: ${err.message}")
                errorMessage = err.message
            }
            if (collected.isEmpty()) {
                sections = emptyList()
            }
            isLoading = false
        }
    }

    LaunchedEffect(pluginsCounter, selectedProviderId, showAdult) {
        if (availableProviders.isNotEmpty()) {
            loadHomeFeed()
        } else {
            sections = emptyList()
        }
    }

    val activeSourceName = selectedProviderId?.let { pluginManager.getPluginName(it) } ?: strings.allSources
    val heroItems = remember(sections) {
        sections.flatMap { it.items }
            .filter { !it.posterUrl.isNullOrBlank() || !it.thumbUrl.isNullOrBlank() }
            .distinctBy { it.slug }
            .take(7)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // TopBar with Android-style JKHX Brand Logo + Slim Pill Provider Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space16, vertical = dimens.space10),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(ShapeTokens.Chip)
                        .background(Brush.linearGradient(semantic.brandGradient)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "JKHX",
                    style = TextStyle(
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.5.sp,
                        letterSpacing = 2.sp,
                        brush = Brush.horizontalGradient(semantic.brandGradient),
                        shadow = Shadow(
                            color = semantic.heroGlow,
                            offset = Offset(0f, 0f),
                            blurRadius = 14f
                        )
                    )
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space6)
            ) {
                Surface(
                    onClick = { showSourceSelector = true },
                    shape = ShapeTokens.LargeChip,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = activeSourceName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 136.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = strings.selectSource,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { loadHomeFeed() },
                    enabled = !isLoading,
                    modifier = Modifier.size(36.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = strings.reload,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(dimens.space16)
        ) {
            if (availableProviders.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(dimens.space24))
                    EmptyStateCard(
                        title = strings.noPluginsTitle,
                        subtitle = strings.noPluginsSubtitle,
                        actionLabel = strings.goToPlugins,
                        onAction = onOpenPluginsTab
                    )
                }
            } else {
                if (heroItems.isNotEmpty()) {
                    item(key = "hero_carousel") {
                        HeroBannerCarousel(
                            items = heroItems,
                            onItemClick = { hero ->
                                val pid = hero.providerId ?: selectedProviderId
                                if (!pid.isNullOrBlank()) {
                                    onOpenDetail(pid, hero.slug, hero.name, hero.posterUrl ?: hero.thumbUrl)
                                }
                            }
                        )
                    }
                }

                if (historyList.isNotEmpty()) {
                    item(key = "continue_watching") {
                        ContinueWatchingSection(
                            historyList = historyList.take(12),
                            onItemClick = { h ->
                                onOpenDetail(h.providerId, h.movieSlug, h.movieName, h.thumbUrl)
                            }
                        )
                    }
                }

                if (isLoading && sections.isEmpty()) {
                    items(2) {
                        Column(verticalArrangement = Arrangement.spacedBy(dimens.space8)) {
                            SectionHeader(title = strings.loading)
                            SkeletonRow()
                        }
                    }
                } else if (sections.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = strings.noFeedTitle,
                            subtitle = errorMessage ?: strings.noFeedSubtitle,
                            actionLabel = strings.reload,
                            onAction = { loadHomeFeed() }
                        )
                    }
                } else {
                    items(
                        items = sections,
                        key = { "${it.title}_${it.slug}_${it.items.firstOrNull()?.slug}" }
                    ) { section ->
                        val sectionProviderId = section.items.firstOrNull()?.providerId ?: selectedProviderId
                        val canSeeMore = !section.slug.isNullOrBlank() && !sectionProviderId.isNullOrBlank()
                        Column(verticalArrangement = Arrangement.spacedBy(dimens.space10)) {
                            SectionHeader(
                                title = section.title,
                                actionText = if (canSeeMore) strings.seeMore else null,
                                onActionClick = if (canSeeMore) {
                                    {
                                        onOpenMovieList(
                                            sectionProviderId!!,
                                            section.title,
                                            section.type,
                                            section.slug
                                        )
                                    }
                                } else null
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = dimens.space16),
                                horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                            ) {
                                items(
                                    items = section.items,
                                    key = { "${it.providerId}_${it.slug}_${it.name}" }
                                ) { item ->
                                    PosterCard(
                                        item = item,
                                        onClick = {
                                            val pid = item.providerId ?: selectedProviderId
                                            if (!pid.isNullOrBlank()) {
                                                onOpenDetail(pid, item.slug, item.name, item.posterUrl ?: item.thumbUrl)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    SharedProviderSelectorModal(
        visible = showSourceSelector,
        providers = availableProviders,
        selectedProviderId = selectedProviderId,
        showAdult = showAdult,
        onSelectProvider = { container.setSelectedProviderId(it) },
        onOpenPluginsClick = onOpenPluginsTab,
        onDismiss = { showSourceSelector = false }
    )
}

@Composable
private fun HeroBannerCarousel(
    items: List<MovieItem>,
    onItemClick: (MovieItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val pagerState = rememberPagerState(pageCount = { items.size })

    val infiniteTransition = rememberInfiniteTransition(label = "hero_ken_burns")
    val kenBurnsScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ken_burns_scale"
    )

    LaunchedEffect(pagerState, items.size) {
        if (items.size <= 1) return@LaunchedEffect
        while (true) {
            delay(5_000L)
            if (!pagerState.isScrollInProgress) {
                val next = (pagerState.currentPage + 1) % items.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimens.heroHeightMobile)
            .padding(horizontal = dimens.space16)
            .clip(ShapeTokens.BannerCard)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            val imageUrl = item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl
            val isActive = page == pagerState.currentPage

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onItemClick(item) }
            ) {
                JkhxAsyncImage(
                    url = imageUrl,
                    contentDescription = item.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (isActive) {
                                scaleX = kenBurnsScale
                                scaleY = kenBurnsScale
                            }
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, semantic.heroOverlayBottom.copy(alpha = 0.92f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = dimens.space16, end = dimens.space16, bottom = dimens.space20),
                    verticalArrangement = Arrangement.spacedBy(dimens.space6)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(ShapeTokens.Badge)
                            .background(semantic.badgeRed)
                            .padding(horizontal = dimens.space8, vertical = dimens.space2)
                    ) {
                        Text(
                            text = strings.heroPreviewBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOfNotNull(item.originName, item.episodeCurrent, item.year?.toString())
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.subText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onItemClick(item) },
                        shape = ShapeTokens.Button
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(dimens.space6))
                        Text(strings.viewInfo)
                    }
                }
            }
        }

        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(dimens.space16),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(items.size) { index ->
                    val selected = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (selected) 18.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.42f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    historyList: List<HistoryEntity>,
    onItemClick: (HistoryEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    Column(verticalArrangement = Arrangement.spacedBy(dimens.space10)) {
        SectionHeader(title = strings.continueWatching)
        LazyRow(
            contentPadding = PaddingValues(horizontal = dimens.space16),
            horizontalArrangement = Arrangement.spacedBy(dimens.space12)
        ) {
            items(historyList, key = { it.id }) { history ->
                val movie = MovieItem(
                    slug = history.movieSlug,
                    name = history.movieName,
                    thumbUrl = history.thumbUrl,
                    posterUrl = history.thumbUrl,
                    providerId = history.providerId,
                    episodeCurrent = history.lastEpisodeName
                )
                PosterCard(
                    item = movie,
                    onClick = { onItemClick(history) }
                )
            }
        }
    }
}
