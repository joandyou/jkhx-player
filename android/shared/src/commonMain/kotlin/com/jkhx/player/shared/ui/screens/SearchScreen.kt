package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.database.entity.StremioAddonEntity
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.model.stremio.StremioCatalogDefinition
import com.jkhx.player.core.model.stremio.StremioManifest
import com.jkhx.player.plugin.manager.stremio.StremioPluginWrapper
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.components.SectionHeader
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private const val KEY_SEARCH_HISTORY = "jkhx_shared_search_history"

private data class DiscoverAddonEntry(
    val entity: StremioAddonEntity,
    val manifest: StremioManifest,
    val catalogs: List<StremioCatalogDefinition>
)

@Composable
fun SearchScreen(
    container: JkhxAppContainer,
    onOpenDetail: (providerId: String, slug: String, name: String, thumbUrl: String?) -> Unit,
    initialQuery: String? = null,
    onInitialQueryConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val pluginManager = container.pluginManager

    val showAdult by container.showAdult.collectAsState()
    val pluginsCounter by pluginManager.pluginsUpdateCounter.collectAsState()

    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var groupedResults by remember { mutableStateOf<Map<String, List<MovieItem>>>(emptyMap()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    var searchHistory by remember {
        mutableStateOf(
            SettingsStore.getString(KEY_SEARCH_HISTORY, "")
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotBlank() }
        )
    }

    // Discover state
    val json = remember { Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true } }
    var discoverAddons by remember { mutableStateOf<List<DiscoverAddonEntry>>(emptyList()) }
    var selectedAddonIdx by remember { mutableIntStateOf(0) }
    var selectedCatalogIdx by remember { mutableIntStateOf(0) }
    var showAddonMenu by remember { mutableStateOf(false) }
    var discoverItems by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var discoverSourceLabel by remember { mutableStateOf<String?>(null) }
    var isDiscoverLoading by remember { mutableStateOf(false) }
    var discoverJob by remember { mutableStateOf<Job?>(null) }

    fun saveHistoryKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.length < 2) return
        val updated = (listOf(clean) + searchHistory.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
        searchHistory = updated
        SettingsStore.putString(KEY_SEARCH_HISTORY, updated.joinToString("\n"))
    }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun executeSearch(targetQuery: String = query, saveHistory: Boolean = false) {
        val trimmed = targetQuery.trim()
        if (saveHistory) dismissKeyboard()
        if (trimmed.isBlank()) {
            searchJob?.cancel()
            isSearching = false
            hasSearched = false
            groupedResults = emptyMap()
            return
        }
        if (saveHistory) saveHistoryKeyword(trimmed)
        searchJob?.cancel()
        searchJob = scope.launch {
            isSearching = true
            hasSearched = true
            val acc = linkedMapOf<String, MutableList<MovieItem>>()
            groupedResults = emptyMap()
            runCatching {
                pluginManager.searchAll(
                    keyword = trimmed,
                    page = 1,
                    includeAdult = showAdult
                ).collect { batch ->
                    batch.forEach { item ->
                        val pid = item.providerId ?: "unknown"
                        acc.getOrPut(pid) { mutableListOf() }.add(item)
                    }
                    groupedResults = acc.mapValues { it.value.toList() }
                }
            }.onFailure { err ->
                JkhxLogger.warn("App", "Search error: ${err.message}")
            }
            isSearching = false
        }
    }

    LaunchedEffect(initialQuery) {
        val pending = initialQuery?.trim()
        if (!pending.isNullOrBlank()) {
            query = pending
            executeSearch(targetQuery = pending, saveHistory = true)
            onInitialQueryConsumed()
        }
    }

    fun loadDiscoverContent() {
        discoverJob?.cancel()
        discoverJob = scope.launch {
            isDiscoverLoading = true
            val currentAddon = discoverAddons.getOrNull(selectedAddonIdx)
            val currentCatalog = currentAddon?.catalogs?.getOrNull(selectedCatalogIdx)

            if (currentAddon != null && currentCatalog != null) {
                discoverSourceLabel = currentAddon.manifest.name
                val items = runCatching {
                    val previews = pluginManager.getStremioClient().fetchCatalog(
                        manifestUrl = currentAddon.entity.url,
                        type = currentCatalog.type,
                        id = currentCatalog.id,
                        skip = 0
                    )
                    val pid = StremioPluginWrapper.makePluginId(currentAddon.manifest.id)
                    previews.map { m ->
                        val isSeries = m.type.equals("series", ignoreCase = true) || m.type.equals("tv", ignoreCase = true)
                        MovieItem(
                            slug = "${m.type}__${m.id}",
                            name = m.name.orEmpty().ifBlank { m.id },
                            thumbUrl = m.poster,
                            posterUrl = m.poster,
                            year = m.releaseInfo?.take(4)?.toIntOrNull(),
                            type = if (isSeries) "series" else "single",
                            providerId = pid
                        )
                    }
                }.getOrDefault(emptyList())
                discoverItems = items
            } else {
                // Fallback: first enabled JS plugin feed so Discover is never empty
                val fallback = pluginManager.getInstalledRecords().firstOrNull { record ->
                    record.isEnabled &&
                        !record.manifest.isStremioAddon &&
                        (showAdult || (!record.manifest.isAdult && !pluginManager.isAdultProvider(record.manifest.id)))
                }
                if (fallback != null) {
                    discoverSourceLabel = fallback.manifest.name
                    val sections = runCatching {
                        pluginManager.getPlugin(fallback.manifest.id)?.getHome()?.sections.orEmpty()
                    }.getOrDefault(emptyList())
                    discoverItems = sections
                        .flatMap { sec -> sec.items.map { item -> if (item.providerId.isNullOrBlank()) item.copy(providerId = fallback.manifest.id) else item } }
                        .distinctBy { it.slug }
                        .take(30)
                } else {
                    discoverSourceLabel = null
                    discoverItems = emptyList()
                }
            }
            isDiscoverLoading = false
        }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchJob?.cancel()
            isSearching = false
            hasSearched = false
            groupedResults = emptyMap()
        } else if (trimmed.length >= 2) {
            delay(450L)
            executeSearch(trimmed, saveHistory = false)
        }
    }

    LaunchedEffect(pluginsCounter, showAdult) {
        val entities = runCatching { pluginManager.getStremioAddons() }.getOrDefault(emptyList())
        val entries = entities.filter { it.isEnabled }.mapNotNull { entity ->
            runCatching {
                val manifest = json.decodeFromString<StremioManifest>(entity.manifestJson)
                val browseCatalogs = manifest.catalogs.filter { cat ->
                    !cat.extra.any { it.name.equals("search", ignoreCase = true) && it.isRequired }
                }
                if (browseCatalogs.isNotEmpty()) {
                    DiscoverAddonEntry(entity = entity, manifest = manifest, catalogs = browseCatalogs)
                } else null
            }.getOrNull()
        }
        discoverAddons = entries
        if (selectedAddonIdx >= entries.size) selectedAddonIdx = 0
        selectedCatalogIdx = 0
        loadDiscoverContent()
    }

    LaunchedEffect(selectedAddonIdx, selectedCatalogIdx) {
        if (discoverAddons.isNotEmpty()) {
            loadDiscoverContent()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { dismissKeyboard() })
            }
    ) {
        Text(
            text = strings.searchTitle,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = dimens.space16, vertical = dimens.space10)
        )

        // Sleek unified search pill
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space16)
                .height(46.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = semantic.subText,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = strings.searchPlaceholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.subText.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { executeSearch(query, saveHistory = true) }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            query = ""
                            searchJob?.cancel()
                            isSearching = false
                            hasSearched = false
                            groupedResults = emptyMap()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = null,
                            tint = semantic.subText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(dimens.space10))

        when {
            hasSearched && isSearching && groupedResults.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            hasSearched && !isSearching && groupedResults.isEmpty() -> {
                EmptyStateCard(
                    title = strings.searchNoResultsTitle,
                    subtitle = strings.searchNoResultsSubtitle
                )
            }
            hasSearched -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(dimens.space16)
                ) {
                    val entries = groupedResults.entries.toList()
                    items(entries, key = { it.key }) { (providerId, itemsList) ->
                        val providerName = pluginManager.getPluginName(providerId)
                        Column(verticalArrangement = Arrangement.spacedBy(dimens.space10)) {
                            SectionHeader(
                                title = "$providerName (${itemsList.size} ${strings.searchResultsCount})"
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = dimens.space16),
                                horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                            ) {
                                items(
                                    items = itemsList,
                                    key = { "${providerId}_${it.slug}_${it.name}" }
                                ) { item ->
                                    PosterCard(
                                        item = item,
                                        onClick = {
                                            dismissKeyboard()
                                            val pid = item.providerId ?: providerId
                                            onOpenDetail(pid, item.slug, item.name, item.posterUrl ?: item.thumbUrl)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                // Recent search history chips
                if (searchHistory.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimens.space16),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.recentSearches,
                            style = MaterialTheme.typography.labelLarge,
                            color = semantic.subText
                        )
                        TextButton(
                            onClick = {
                                searchHistory = emptyList()
                                SettingsStore.remove(KEY_SEARCH_HISTORY)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(strings.clearHistory, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = dimens.space16),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(searchHistory, key = { it }) { keyword ->
                            Surface(
                                onClick = {
                                    query = keyword
                                    executeSearch(keyword, saveHistory = true)
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = null,
                                        tint = semantic.subText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = keyword,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(dimens.space10))
                }

                // Discover header + Addon selector + Refresh
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dimens.space16),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.discoverTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (discoverAddons.isNotEmpty()) {
                            val activeAddon = discoverAddons.getOrNull(selectedAddonIdx)
                            Box {
                                Surface(
                                    onClick = { showAddonMenu = true },
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = activeAddon?.manifest?.name.orEmpty(),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 130.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showAddonMenu,
                                    onDismissRequest = { showAddonMenu = false }
                                ) {
                                    discoverAddons.forEachIndexed { idx, entry ->
                                        DropdownMenuItem(
                                            text = { Text(entry.manifest.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                showAddonMenu = false
                                                selectedAddonIdx = idx
                                                selectedCatalogIdx = 0
                                            }
                                        )
                                    }
                                }
                            }
                        } else if (!discoverSourceLabel.isNullOrBlank()) {
                            Text(
                                text = discoverSourceLabel.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.subText
                            )
                        }
                        IconButton(
                            onClick = { loadDiscoverContent() },
                            enabled = !isDiscoverLoading,
                            modifier = Modifier.size(32.dp)
                        ) {
                            if (isDiscoverLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = strings.reload,
                                    tint = semantic.subText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Catalog filter chips for active Addon
                val activeCatalogs = discoverAddons.getOrNull(selectedAddonIdx)?.catalogs.orEmpty()
                if (activeCatalogs.size > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = dimens.space16),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(activeCatalogs) { idx, cat ->
                            val rawTitle = cat.name?.takeIf { it.isNotBlank() } ?: "${cat.type} • ${cat.id}"
                            FilterChip(
                                selected = idx == selectedCatalogIdx,
                                onClick = { selectedCatalogIdx = idx },
                                label = { Text(StremioPluginWrapper.cleanCatalogTitle(rawTitle)) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (isDiscoverLoading && discoverItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (discoverItems.isEmpty()) {
                    EmptyStateCard(
                        title = strings.searchEmptyTitle,
                        subtitle = strings.searchEmptySubtitle
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(discoverItems, key = { "${it.providerId}_${it.slug}_${it.name}" }) { item ->
                            DiscoverPosterCard(
                                item = item,
                                onClick = {
                                    dismissKeyboard()
                                    val pid = item.providerId ?: return@DiscoverPosterCard
                                    onOpenDetail(pid, item.slug, item.name, item.posterUrl ?: item.thumbUrl)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverPosterCard(
    item: MovieItem,
    onClick: () -> Unit
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val imageUrl = item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeTokens.Card)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(ShapeTokens.Card)
                .border(1.dp, semantic.cardBorder, ShapeTokens.Card)
        ) {
            JkhxAsyncImage(
                url = imageUrl,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
            )
            val badge = item.episodeCurrent?.takeIf { it.isNotBlank() }
                ?: item.year?.toString()
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(dimens.space4)
                        .clip(ShapeTokens.Badge)
                        .background(semantic.badgeDark)
                        .padding(horizontal = dimens.space6, vertical = dimens.space2)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(dimens.space6))
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
