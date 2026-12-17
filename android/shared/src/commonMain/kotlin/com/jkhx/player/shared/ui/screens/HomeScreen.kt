package com.jkhx.player.shared.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.HomeSection
import com.jkhx.player.core.model.MenuItem
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.JkhxLogoOrFallback
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.components.SectionHeader
import com.jkhx.player.shared.ui.components.SharedProviderSelectorModal
import com.jkhx.player.shared.ui.components.SkeletonRow
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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
    var quickCategories by remember { mutableStateOf<List<HomeSection>>(emptyList()) }
    var menuItems by remember { mutableStateOf<List<MenuItem>>(emptyList()) }
    var selectedMenuIndex by remember { mutableIntStateOf(0) }
    var expandedMenuIndex by remember { mutableStateOf<Int?>(null) }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()

    var isLoading by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading) {
        if (!isLoading) isPullRefreshing = false
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSourceSelector by remember { mutableStateOf(false) }
    var showAllContinueWatching by remember { mutableStateOf(false) }
    var selectedHistoryForAction by remember { mutableStateOf<HistoryEntity?>(null) }

    fun deleteHistoryItem(item: HistoryEntity) {
        scope.launch {
            runCatching { container.database?.historyDao()?.delete(item.id) }
        }
    }

    val availableProviders = remember(pluginsCounter, showAdult) {
        pluginManager.getInstalledRecords().filter { record ->
            record.isEnabled &&
                (!record.manifest.isStremioAddon || record.manifest.hasCatalogs) &&
                (showAdult || (!record.manifest.isAdult && !pluginManager.isAdultProvider(record.manifest.id)))
        }
    }

    val effectiveProviderId = remember(selectedProviderId, availableProviders) {
        val current = selectedProviderId?.takeIf { id ->
            availableProviders.any { it.manifest.id == id }
        }
        current ?: availableProviders.firstOrNull()?.manifest?.id
    }

    LaunchedEffect(effectiveProviderId, selectedProviderId) {
        if (effectiveProviderId != null && effectiveProviderId != selectedProviderId) {
            container.setSelectedProviderId(effectiveProviderId)
        }
    }

    fun loadHomeFeed(forceRefresh: Boolean = false) {
        loadJob?.cancel()
        val targetId = effectiveProviderId
        if (targetId.isNullOrBlank()) {
            sections = emptyList()
            quickCategories = emptyList()
            menuItems = emptyList()
            selectedMenuIndex = 0
            expandedMenuIndex = null
            isLoading = false
            return
        }
        loadJob = scope.launch {
            isLoading = true
            errorMessage = null
            sections = emptyList()
            quickCategories = emptyList()
            menuItems = emptyList()
            selectedMenuIndex = 0
            expandedMenuIndex = null

            val collected = mutableListOf<HomeSection>()
            runCatching {
                val plugin = pluginManager.getPlugin(targetId)
                    ?: error("Plugin $targetId not loaded")
                val home = plugin.getHome()
                home.sections.forEach { sec ->
                    val mapped = sec.copy(items = sec.items.map {
                        if (it.providerId.isNullOrBlank()) it.copy(providerId = plugin.id) else it
                    })
                    if (mapped.items.isNotEmpty()) collected.add(mapped)
                }
                sections = collected.toList()
                quickCategories = if (home.quickCategories.isNotEmpty()) {
                    home.quickCategories
                } else {
                    collected.toList()
                }

                // Làm giàu ClearLogo & metadata TMDB cho 8 phim Hero Banner khi người dùng đã nhập TMDB API Key
                val firstSec = collected.firstOrNull()
                val isMovieOrSeriesProvider = !pluginManager.isAdultProvider(targetId) &&
                    !pluginManager.isComicProvider(targetId) &&
                    !pluginManager.isNovelProvider(targetId) &&
                    !pluginManager.isLiveProvider(targetId)
                if (com.jkhx.player.core.network.tmdb.TmdbConfig.hasApiKey() &&
                    firstSec != null &&
                    firstSec.items.isNotEmpty() &&
                    isMovieOrSeriesProvider
                ) {
                    scope.launch {
                        runCatching {
                            val heroCandidates = firstSec.items.take(8)
                            val enrichedHero = coroutineScope {
                                heroCandidates.map { item ->
                                    async {
                                        if (item.logoUrl.isNullOrBlank() || item.overview.isNullOrBlank()) {
                                            container.tmdbRepository.enrichMovieItem(item)
                                        } else {
                                            item
                                        }
                                    }
                                }.awaitAll()
                            }
                            if (sections.isNotEmpty()) {
                                val remaining = if (firstSec.items.size > 8) firstSec.items.drop(8) else emptyList()
                                sections = listOf(firstSec.copy(items = enrichedHero + remaining)) + sections.drop(1)
                            }
                        }
                    }
                }

                val remoteMenu = runCatching { plugin.getMenu(forceRefresh = forceRefresh) }.getOrNull()
                menuItems = if (!remoteMenu.isNullOrEmpty()) {
                    remoteMenu
                } else {
                    collected.map { sec ->
                        MenuItem(
                            title = sec.title,
                            isDropdown = false,
                            type = sec.type,
                            slug = sec.slug
                        )
                    }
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

    LaunchedEffect(pluginsCounter, effectiveProviderId, showAdult) {
        if (availableProviders.isNotEmpty() && !effectiveProviderId.isNullOrBlank()) {
            loadHomeFeed(forceRefresh = false)
        } else {
            loadJob?.cancel()
            sections = emptyList()
            quickCategories = emptyList()
            menuItems = emptyList()
        }
    }

    val activeSourceName = effectiveProviderId?.let { pluginManager.getPluginName(it) } ?: strings.selectSource
    val heroItems = remember(sections) {
        sections.flatMap { it.items }
            .filter { !it.posterUrl.isNullOrBlank() || !it.thumbUrl.isNullOrBlank() }
            .distinctBy { it.slug }
            .take(7)
    }
    val effectiveQuickCategories = remember(quickCategories, sections) {
        if (quickCategories.isNotEmpty()) quickCategories else sections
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
                    onClick = { loadHomeFeed(forceRefresh = true) },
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

        // Category Menu Bar (matching Android)
        if (menuItems.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = dimens.space16, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(menuItems) { index, menuItem ->
                    val isSelected = selectedMenuIndex == index
                    val chipBg = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.50f)
                    val chipTextColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.92f)
                    val chipBorder = if (isSelected) Modifier else Modifier.border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.22f),
                        shape = CircleShape
                    )
                    if (menuItem.hasDropdown) {
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(chipBg)
                                    .then(chipBorder)
                                    .clickable {
                                        expandedMenuIndex = if (expandedMenuIndex == index) null else index
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = menuItem.title,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = chipTextColor,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = chipTextColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = expandedMenuIndex == index,
                                onDismissRequest = { expandedMenuIndex = null },
                                modifier = Modifier
                                    .heightIn(max = 360.dp)
                                    .background(MaterialTheme.colorScheme.surface)
                            ) {
                                menuItem.actualItems.forEach { subItem ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = subItem.displayTitle,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            expandedMenuIndex = null
                                            selectedMenuIndex = index
                                            effectiveProviderId?.let { pid ->
                                                onOpenMovieList(pid, subItem.displayTitle, menuItem.categoryType, subItem.slug)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(chipBg)
                                .then(chipBorder)
                                .clickable {
                                    selectedMenuIndex = index
                                    if (menuItem.slug == "home" || menuItem.slug.isNullOrBlank()) {
                                        scope.launch { listState.animateScrollToItem(0) }
                                    } else {
                                        val matchingIdx = sections.indexOfFirst {
                                            it.title.equals(menuItem.title, ignoreCase = true) ||
                                                (!it.slug.isNullOrBlank() && it.slug.equals(menuItem.slug, ignoreCase = true))
                                        }
                                        if (matchingIdx >= 0) {
                                            val headerOffset = (if (heroItems.isNotEmpty()) 1 else 0) +
                                                (if (historyList.isNotEmpty()) 1 else 0)
                                            scope.launch {
                                                listState.animateScrollToItem(headerOffset + matchingIdx)
                                            }
                                        } else {
                                            effectiveProviderId?.let { pid ->
                                                onOpenMovieList(pid, menuItem.title, menuItem.categoryType, menuItem.slug)
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = menuItem.title,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = chipTextColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = {
                if (availableProviders.isNotEmpty() && !isLoading) {
                    isPullRefreshing = true
                    loadHomeFeed(forceRefresh = true)
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
        LazyColumn(
            state = listState,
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
                                val pid = hero.providerId ?: effectiveProviderId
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
                            onExpandClick = { showAllContinueWatching = true },
                            onItemClick = { h ->
                                onOpenDetail(h.providerId, h.movieSlug, h.movieName, h.thumbUrl)
                            },
                            onItemLongClick = { h -> selectedHistoryForAction = h },
                            onItemDelete = ::deleteHistoryItem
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
                            onAction = { loadHomeFeed(forceRefresh = true) }
                        )
                    }
                } else {
                    items(
                        items = sections,
                        key = { "${it.title}_${it.slug}_${it.items.firstOrNull()?.slug}" }
                    ) { section ->
                        val sectionProviderId = section.items.firstOrNull()?.providerId ?: effectiveProviderId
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
                                            val pid = item.providerId ?: effectiveProviderId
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
        } // End PullToRefreshBox
    }

    SharedProviderSelectorModal(
        visible = showSourceSelector,
        providers = availableProviders,
        selectedProviderId = effectiveProviderId,
        showAdult = showAdult,
        onSelectProvider = { container.setSelectedProviderId(it) },
        onOpenPluginsClick = onOpenPluginsTab,
        onDismiss = { showSourceSelector = false }
    )

    if (showAllContinueWatching) {
        ContinueWatchingFullSheet(
            historyList = historyList,
            providerNameResolver = { pid -> pluginManager.getPluginName(pid) },
            onItemClick = { h ->
                showAllContinueWatching = false
                onOpenDetail(h.providerId, h.movieSlug, h.movieName, h.thumbUrl)
            },
            onItemDelete = ::deleteHistoryItem,
            onClearAll = {
                scope.launch {
                    runCatching { container.database?.historyDao()?.clearAll() }
                }
                showAllContinueWatching = false
            },
            onDismiss = { showAllContinueWatching = false }
        )
    }

    selectedHistoryForAction?.let { target ->
        AlertDialog(
            onDismissRequest = { selectedHistoryForAction = null },
            title = {
                Text(
                    text = target.movieName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                val ep = target.lastEpisodeName?.takeIf { it.isNotBlank() }
                if (ep != null) {
                    Text(text = ep, color = semantic.subText)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteHistoryItem(target)
                        selectedHistoryForAction = null
                    }
                ) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        selectedHistoryForAction = null
                        onOpenDetail(target.providerId, target.movieSlug, target.movieName, target.thumbUrl)
                    }
                ) {
                    Text(strings.watchNow)
                }
            }
        )
    }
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

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isWideHero = maxWidth >= 600.dp
        val heroHeight = if (isWideHero) {
            (maxWidth * 0.44f).coerceIn(320.dp, 540.dp)
        } else {
            dimens.heroHeightMobile
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .padding(horizontal = if (isWideHero) 0.dp else dimens.space16)
                .clip(if (isWideHero) RoundedCornerShape(0.dp) else ShapeTokens.BannerCard)
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                val backdropUrl = if (isWideHero) {
                    item.thumbUrl?.takeIf { it.isNotBlank() } ?: item.posterUrl
                } else {
                    item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl
                }
                val posterUrl = item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl
                val isActive = page == pagerState.currentPage

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onItemClick(item) }
                ) {
                    JkhxAsyncImage(
                        url = backdropUrl,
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
                    if (isWideHero) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to Color.Black.copy(alpha = 0.85f),
                                        0.48f to Color.Black.copy(alpha = 0.52f),
                                        0.76f to Color.Black.copy(alpha = 0.14f),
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
                                    colors = listOf(Color.Transparent, semantic.heroOverlayBottom.copy(alpha = 0.94f))
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = if (isWideHero) dimens.space24 else dimens.space16,
                                end = if (isWideHero) dimens.space24 else dimens.space16,
                                bottom = dimens.space20
                            ),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(dimens.space20)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = if (isWideHero) Alignment.Start else Alignment.CenterHorizontally,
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
                            JkhxLogoOrFallback(
                                logoUrl = item.logoUrl,
                                contentDescription = item.name,
                                alignment = if (isWideHero) Alignment.CenterStart else Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth(if (isWideHero) 0.65f else 0.90f)
                                    .heightIn(max = if (isWideHero) 72.dp else 56.dp),
                                fallback = {
                                    Text(
                                        text = item.name,
                                        style = if (isWideHero) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = if (isWideHero) TextAlign.Start else TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                            val sub = listOfNotNull(item.originName, item.episodeCurrent, item.year?.toString())
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.subText,
                                    textAlign = if (isWideHero) TextAlign.Start else TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isWideHero && !item.overview.isNullOrBlank()) {
                                Text(
                                    text = item.overview!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(0.82f)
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

                        if (!posterUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .height(
                                        if (isWideHero) (heroHeight * 0.62f).coerceIn(180.dp, 310.dp)
                                        else (heroHeight * 0.36f).coerceIn(145.dp, 195.dp)
                                    )
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            ) {
                                JkhxAsyncImage(
                                    url = posterUrl,
                                    contentDescription = item.name,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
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
}

@Composable
private fun ContinueWatchingSection(
    historyList: List<HistoryEntity>,
    onExpandClick: () -> Unit,
    onItemClick: (HistoryEntity) -> Unit,
    onItemLongClick: (HistoryEntity) -> Unit,
    onItemDelete: (HistoryEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    Column(verticalArrangement = Arrangement.spacedBy(dimens.space10)) {
        SectionHeader(
            title = strings.continueWatching,
            actionText = strings.seeMore,
            onActionClick = onExpandClick
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = dimens.space16),
            horizontalArrangement = Arrangement.spacedBy(dimens.space12)
        ) {
            items(historyList, key = { it.id }) { history ->
                ContinueWatchingItemCard(
                    history = history,
                    onClick = { onItemClick(history) },
                    onLongClick = { onItemLongClick(history) },
                    onDelete = { onItemDelete(history) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueWatchingItemCard(
    history: HistoryEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val progress = if (history.durationMs > 0L) {
        (history.positionMs.toFloat() / history.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .width(dimens.cardWidthMobile)
            .clip(ShapeTokens.Card)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(ShapeTokens.Card)
                .border(1.dp, semantic.cardBorder, ShapeTokens.Card)
        ) {
            JkhxAsyncImage(
                url = history.thumbUrl,
                contentDescription = history.movieName,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = strings.delete,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }

            history.lastEpisodeName?.takeIf { it.isNotBlank() }?.let { ep ->
                Text(
                    text = ep,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
            }

            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = history.movieName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContinueWatchingFullSheet(
    historyList: List<HistoryEntity>,
    providerNameResolver: (String) -> String,
    onItemClick: (HistoryEntity) -> Unit,
    onItemDelete: (HistoryEntity) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(bottom = dimens.space16)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space16, vertical = dimens.space8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${strings.continueWatching} (${historyList.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (historyList.isNotEmpty()) {
                        TextButton(onClick = onClearAll) {
                            Text(strings.clearAll, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = strings.close,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (historyList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dimens.space24),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.emptyHistoryTitle,
                        color = semantic.subText
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = dimens.space16, vertical = dimens.space8),
                    verticalArrangement = Arrangement.spacedBy(dimens.space10)
                ) {
                    items(historyList, key = { it.id }) { item ->
                        val providerName = remember(item.providerId) { providerNameResolver(item.providerId) }
                        val progress = if (item.durationMs > 0L) {
                            (item.positionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = ShapeTokens.Card,
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ShapeTokens.Card)
                                .clickable { onItemClick(item) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(dimens.space10),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                            ) {
                                JkhxAsyncImage(
                                    url = item.thumbUrl,
                                    contentDescription = item.movieName,
                                    modifier = Modifier
                                        .width(56.dp)
                                        .aspectRatio(2f / 3f)
                                        .clip(ShapeTokens.SmallPill)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = item.movieName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = listOfNotNull(
                                        providerName.takeIf { it.isNotBlank() },
                                        item.lastEpisodeName?.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.subText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (progress > 0f) {
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(ShapeTokens.SmallPill),
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                                        )
                                    }
                                }
                                IconButton(onClick = { onItemDelete(item) }) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = strings.delete,
                                        tint = semantic.subText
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
