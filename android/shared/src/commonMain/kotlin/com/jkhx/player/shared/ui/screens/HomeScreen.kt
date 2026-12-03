package com.jkhx.player.shared.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.HomeSection
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.components.SectionHeader
import com.jkhx.player.shared.ui.components.SkeletonRow
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    container: JkhxAppContainer,
    onOpenPluginsTab: () -> Unit,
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
    var previewItem by remember { mutableStateOf<MovieItem?>(null) }

    val availableProviders = remember(pluginsCounter, showAdult) {
        pluginManager.getInstalledRecords().filter { record ->
            record.isEnabled && (showAdult || (!record.manifest.isAdult && !pluginManager.isAdultProvider(record.manifest.id)))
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
    val heroItem = remember(sections) {
        sections.firstOrNull()?.items?.firstOrNull { !it.posterUrl.isNullOrBlank() || !it.thumbUrl.isNullOrBlank() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // TopBar with Provider Selector + Fallback Refresh Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space16, vertical = dimens.space10),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.homeTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space4)
            ) {
                FilledTonalButton(
                    onClick = { showSourceSelector = true },
                    shape = ShapeTokens.Button,
                    contentPadding = PaddingValues(horizontal = dimens.space12, vertical = dimens.space6)
                ) {
                    Text(
                        text = activeSourceName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = strings.selectSource)
                }

                IconButton(
                    onClick = { loadHomeFeed() },
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = strings.reload,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = dimens.space24),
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
                heroItem?.let { hero ->
                    item(key = "hero_${hero.providerId}_${hero.slug}") {
                        HeroBanner(
                            item = hero,
                            onInfoClick = { previewItem = hero }
                        )
                    }
                }

                if (historyList.isNotEmpty()) {
                    item(key = "continue_watching") {
                        ContinueWatchingSection(
                            historyList = historyList.take(12),
                            onItemClick = { h ->
                                previewItem = MovieItem(
                                    slug = h.movieSlug,
                                    name = h.movieName,
                                    thumbUrl = h.thumbUrl,
                                    posterUrl = h.thumbUrl,
                                    providerId = h.providerId,
                                    episodeCurrent = h.lastEpisodeName
                                )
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
                        Column(verticalArrangement = Arrangement.spacedBy(dimens.space10)) {
                            SectionHeader(title = section.title)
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
                                        onClick = { previewItem = item }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourceSelector) {
        AlertDialog(
            onDismissRequest = { showSourceSelector = false },
            title = { Text(strings.selectSource) },
            text = {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    item {
                        SourceOptionRow(
                            label = strings.allSources,
                            selected = selectedProviderId == null,
                            onClick = {
                                container.setSelectedProviderId(null)
                                showSourceSelector = false
                            }
                        )
                    }
                    items(availableProviders, key = { it.manifest.id }) { record ->
                        SourceOptionRow(
                            label = record.manifest.name,
                            selected = selectedProviderId == record.manifest.id,
                            onClick = {
                                container.setSelectedProviderId(record.manifest.id)
                                showSourceSelector = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSourceSelector = false }) {
                    Text(strings.close)
                }
            }
        )
    }

    previewItem?.let { item ->
        MoviePreviewDialog(
            item = item,
            providerName = item.providerId?.let { pluginManager.getPluginName(it) },
            onDismiss = { previewItem = null }
        )
    }
}

@Composable
private fun HeroBanner(
    item: MovieItem,
    onInfoClick: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val imageUrl = item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(dimens.heroHeightMobile)
            .padding(horizontal = dimens.space16)
            .clip(ShapeTokens.BannerCard)
            .clickable(onClick = onInfoClick)
    ) {
        JkhxAsyncImage(
            url = imageUrl,
            contentDescription = item.name,
            modifier = Modifier.fillMaxSize()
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
                .padding(dimens.space16),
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
                onClick = onInfoClick,
                shape = ShapeTokens.Button
            ) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(dimens.space6))
                Text(strings.viewInfo)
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

@Composable
private fun SourceOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun MoviePreviewDialog(
    item: MovieItem,
    providerName: String?,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = item.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(dimens.space8)) {
                item.originName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = semantic.subText)
                }
                val details = listOfNotNull(
                    providerName,
                    item.year?.takeIf { it > 0 }?.toString(),
                    item.quality?.takeIf { it.isNotBlank() },
                    item.episodeCurrent?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (details.isNotBlank()) {
                    Text(details, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = strings.phase3bNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.subText
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.close)
            }
        }
    )
}
