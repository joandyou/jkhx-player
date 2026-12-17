package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.model.Subtitle
import com.jkhx.player.core.network.stremio.StremioBridgeClient
import com.jkhx.player.plugin.manager.stremio.StremioPluginWrapper
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.components.JkhxLogoOrFallback
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

data class SharedStreamOption(
    val id: String,
    val groupLabel: String,
    val title: String,
    val badge: String?,
    val stream: EpisodeStream,
    val isAddon: Boolean
)

@Composable
fun StreamSelectionScreen(
    container: JkhxAppContainer,
    providerId: String,
    detail: MovieDetail,
    server: EpisodeServer,
    episode: EpisodeData,
    onBack: () -> Unit,
    onOpenReader: (EpisodeStream) -> Unit,
    onPlayStream: (SharedStreamOption, List<SharedStreamOption>) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()
    val pluginManager = container.pluginManager

    var isResolving by remember { mutableStateOf(true) }
    var streamOptions by remember { mutableStateOf<List<SharedStreamOption>>(emptyList()) }
    var selectedGroupFilter by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var redirectedToReader by remember { mutableStateOf(false) }
    var p2pAlertMessage by remember { mutableStateOf<String?>(null) }

    fun resolveAll() {
        scope.launch {
            isResolving = true
            errorMsg = null
            redirectedToReader = false
            selectedGroupFilter = null

            // Save history record when opening episode (preserve existing watch progress!)
            runCatching {
                val historyId = "$providerId:${detail.slug}"
                val progressId = "$providerId:${detail.slug}:${episode.id}"
                val existingHistory = container.database?.historyDao()?.getAllHistorySync()?.firstOrNull { it.id == historyId }
                val existingProgress = container.database?.playbackProgressDao()?.getProgress(progressId)
                val preservedPos = existingProgress?.positionMs
                    ?: existingHistory?.takeIf { it.lastEpisodeId == episode.id }?.positionMs
                    ?: 0L
                val preservedDur = existingProgress?.durationMs
                    ?: existingHistory?.takeIf { it.lastEpisodeId == episode.id }?.durationMs
                    ?: 0L
                container.database?.historyDao()?.upsert(
                    HistoryEntity(
                        id = historyId,
                        providerId = providerId,
                        movieSlug = detail.slug,
                        movieName = detail.name,
                        thumbUrl = detail.posterUrl ?: detail.thumbUrl,
                        lastEpisodeId = episode.id,
                        lastEpisodeName = episode.name,
                        positionMs = preservedPos,
                        durationMs = preservedDur
                    )
                )
            }

            val results = mutableListOf<SharedStreamOption>()

            val primaryDeferred = async {
                runCatching {
                    val plugin = pluginManager.getPlugin(providerId) ?: return@runCatching null
                    plugin.getStream(episode)
                }.getOrElse { err ->
                    if (err !is kotlinx.coroutines.CancellationException) {
                        JkhxLogger.warn("App", "Primary stream resolve error: ${err.message}")
                        errorMsg = err.message
                    }
                    null
                }
            }

            val addonsDeferred = async {
                val addons = pluginManager.getActiveStreamAddons()
                if (addons.isEmpty()) return@async emptyList<SharedStreamOption>()
                val baseId = detail.imdbId?.takeIf { it.isNotBlank() }
                    ?: detail.slug.takeIf { it.startsWith("tt") }
                    ?: return@async emptyList()
                val isSeries = detail.episodes.sumOf { it.episodes.size } > 1 ||
                    detail.type.equals("series", ignoreCase = true)
                val stremioType = if (isSeries) "series" else "movie"
                val videoId = if (isSeries) {
                    val season = episode.season ?: 1
                    val epNum = episode.number ?: 1
                    "$baseId:$season:$epNum"
                } else {
                    baseId
                }

                addons.map { (manifestUrl, manifest) ->
                    async {
                        runCatching {
                            val streams = pluginManager.getStremioClient().fetchStreams(manifestUrl, stremioType, videoId)
                            streams.mapIndexedNotNull { idx, st ->
                                val allowTorrent = container.isTorrentStreamingEnabled()
                                val engineMode = container.getStreamingEngineMode()
                                val torrUrl = container.getTorrServerUrl()
                                val stremioUrl = container.getStremioServerUrl()
                                val torrAuth = container.getTorrServerAuthHeader()
                                val resolvedUrl = st.effectiveUrl
                                    ?: if (allowTorrent && !st.infoHash.isNullOrBlank()) {
                                        if (engineMode == "stremio" && stremioUrl.isNotBlank()) {
                                            val base = pluginManager.getStremioClient().normalizeServerUrl(stremioUrl)
                                            val hash = st.infoHash!!.trim().lowercase()
                                            val fIdx = st.fileIdx ?: 0
                                            "$base/$hash/$fIdx"
                                        } else if (torrUrl.isNotBlank()) {
                                            StremioBridgeClient.buildTorrServerStreamUrl(
                                                rawServerUrl = torrUrl,
                                                infoHash = st.infoHash!!,
                                                fileIndex1Based = (st.fileIdx ?: 0) + 1
                                            )
                                        } else {
                                            null
                                        }
                                    } else null
                                val isUnconfiguredP2p = resolvedUrl == null && !st.infoHash.isNullOrBlank()
                                val url = resolvedUrl ?: if (isUnconfiguredP2p) "" else return@mapIndexedNotNull null
                                val streamHeaders = if (!isUnconfiguredP2p && resolvedUrl != st.effectiveUrl && engineMode != "stremio" && !torrAuth.isNullOrBlank()) {
                                    mapOf("Authorization" to torrAuth)
                                } else {
                                    emptyMap()
                                }
                                val inferredType = if (isUnconfiguredP2p) {
                                    "torrent"
                                } else {
                                    StremioPluginWrapper.inferStreamType(
                                        streamUrl = url,
                                        rawType = st.type,
                                        metaText = st.displayTitle
                                    )
                                }
                                SharedStreamOption(
                                    id = "stremio_${manifest.id}_$idx",
                                    groupLabel = "${strings.stremioAddonsGroup}: ${manifest.name}",
                                    title = st.displayTitle,
                                    badge = detectBadge(st.quality, st.displayTitle),
                                    stream = EpisodeStream(
                                        type = inferredType,
                                        url = url,
                                        headers = streamHeaders,
                                        subtitles = st.subtitles.map { sub ->
                                            Subtitle(
                                                label = sub.lang,
                                                language = sub.lang,
                                                url = sub.url
                                            )
                                        },
                                        torrentInfoHash = st.infoHash
                                    ),
                                    isAddon = true
                                )
                            }
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }

            val primaryStream = primaryDeferred.await()
            if (primaryStream != null) {
                val isReaderStream = primaryStream.type in listOf("image_list", "novel", "text") ||
                    primaryStream.images.isNotEmpty() ||
                    !primaryStream.content.isNullOrBlank()
                if (isReaderStream && !redirectedToReader) {
                    redirectedToReader = true
                    isResolving = false
                    onOpenReader(primaryStream)
                    return@launch
                }
                if (primaryStream.url.isNotBlank()) {
                    val providerName = pluginManager.getPluginName(providerId)
                    results.add(
                        SharedStreamOption(
                            id = "primary_${providerId}_${episode.id}",
                            groupLabel = "${strings.primarySourceGroup}: $providerName",
                            title = "${server.serverName} • ${episode.name}",
                            badge = detectBadge(detail.quality, primaryStream.type),
                            stream = primaryStream,
                            isAddon = false
                        )
                    )
                }
            }

            results.addAll(addonsDeferred.await())
            streamOptions = results
            isResolving = false
        }
    }

    LaunchedEffect(providerId, detail.slug, episode.id) {
        resolveAll()
    }

    val streamsListPanel: @Composable ColumnScope.(showReloadRow: Boolean) -> Unit = { showReloadRow ->
        if (isResolving) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(dimens.space12)
                ) {
                    CircularProgressIndicator()
                    Text(strings.resolvingStreams, style = MaterialTheme.typography.bodyMedium, color = semantic.subText)
                }
            }
        } else if (streamOptions.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = dimens.space24),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    title = strings.noStreamsFound,
                    subtitle = errorMsg ?: strings.noFeedSubtitle,
                    actionLabel = strings.reload,
                    onAction = { resolveAll() }
                )
            }
        } else {
            val groupTabs = remember(streamOptions) {
                streamOptions.groupBy { it.groupLabel }.map { (label, list) -> label to list.size }
            }
            val displayedOptions = remember(streamOptions, selectedGroupFilter) {
                if (selectedGroupFilter == null) streamOptions else streamOptions.filter { it.groupLabel == selectedGroupFilter }
            }

            if (groupTabs.isNotEmpty() || showReloadRow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showReloadRow) {
                        IconButton(
                            onClick = { resolveAll() },
                            enabled = !isResolving,
                            modifier = Modifier.padding(start = dimens.space8)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = strings.reload)
                        }
                    }
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(
                            start = if (showReloadRow) dimens.space4 else dimens.space16,
                            end = dimens.space16,
                            top = dimens.space6,
                            bottom = dimens.space6
                        ),
                        horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                    ) {
                        item(key = "all_sources") {
                            FilterChip(
                                selected = selectedGroupFilter == null,
                                onClick = { selectedGroupFilter = null },
                                label = { Text("${strings.allSources} (${streamOptions.size})", maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                        items(groupTabs, key = { it.first }) { (groupLabel, count) ->
                            val shortLabel = groupLabel.substringAfter(": ", groupLabel)
                            FilterChip(
                                selected = selectedGroupFilter == groupLabel,
                                onClick = { selectedGroupFilter = if (selectedGroupFilter == groupLabel) null else groupLabel },
                                label = { Text("$shortLabel ($count)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = dimens.space16, vertical = dimens.space10),
                verticalArrangement = Arrangement.spacedBy(dimens.space10)
            ) {
                items(displayedOptions, key = { it.id }) { option ->
                    Card(
                        shape = ShapeTokens.Card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeTokens.Card)
                            .clickable {
                                if (!option.stream.torrentInfoHash.isNullOrBlank() && option.stream.url.isBlank()) {
                                    p2pAlertMessage = if (!container.isTorrentStreamingEnabled()) {
                                        strings.streamP2pServerDisabledMsg
                                    } else {
                                        strings.streamP2pServerMissingUrlMsg
                                    }
                                } else if (option.stream.images.isNotEmpty() || !option.stream.content.isNullOrBlank()) {
                                    onOpenReader(option.stream)
                                } else {
                                    onPlayStream(option, streamOptions)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(dimens.space14),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                        ) {
                            Icon(
                                imageVector = if (option.stream.type in listOf("image_list", "novel", "text")) {
                                    Icons.Default.MenuBook
                                } else {
                                    Icons.Default.PlayCircle
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(dimens.space4)
                            ) {
                                Text(
                                    text = option.groupLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${option.stream.type.uppercase()} • ${option.stream.url}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.subText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            option.badge?.let { badge ->
                                Box(
                                    modifier = Modifier
                                        .clip(ShapeTokens.Badge)
                                        .background(semantic.badgeRed)
                                        .padding(horizontal = dimens.space8, vertical = dimens.space4)
                                ) {
                                    Text(badge, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideLayout = maxWidth > maxHeight || maxWidth >= 600.dp
        val backdropUrl = detail.backdropUrl ?: detail.posterUrl

        if (isWideLayout) {
            if (!backdropUrl.isNullOrBlank()) {
                JkhxAsyncImage(
                    url = backdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Black.copy(alpha = 0.78f),
                                0.45f to Color.Black.copy(alpha = 0.60f),
                                1.0f to Color.Black.copy(alpha = 0.72f)
                            )
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = dimens.space16, vertical = dimens.space10),
                horizontalArrangement = Arrangement.spacedBy(dimens.space16)
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight()
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.50f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(40.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back, tint = Color.White)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 52.dp, end = dimens.space8, bottom = dimens.space8)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        JkhxLogoOrFallback(
                            logoUrl = detail.logoUrl,
                            contentDescription = detail.name,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .heightIn(max = 72.dp),
                            fallback = {
                                Text(
                                    text = detail.name,
                                    fontSize = 22.sp,
                                    lineHeight = 27.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "${server.serverName} • ${episode.name}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        val metaLine = buildList {
                            detail.year?.takeIf { it > 0 }?.let { add(it.toString()) }
                            detail.rating?.takeIf { it > 0.0 }?.let { add("★ ${(kotlin.math.round(it * 10.0) / 10.0)}") }
                            detail.genres.take(2).forEach { if (it.isNotBlank()) add(it) }
                        }.joinToString("  •  ")
                        if (metaLine.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val synopsis = (episode.overview?.takeIf { it.isNotBlank() } ?: detail.description)?.trim()
                        if (!synopsis.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = synopsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        streamsListPanel(true)
                    }
                }
            }
        } else {
            // --- BỐ CỤC DỌC (PORTRAIT) CÓ BACKDROP + CLEARLOGO + METADATA ĐỒNG BỘ ---
            if (!backdropUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                ) {
                    JkhxAsyncImage(
                        url = backdropUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                                        MaterialTheme.colorScheme.background
                                    )
                                )
                            )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dimens.space12, vertical = dimens.space8),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.48f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back, tint = Color.White)
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.48f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(onClick = { resolveAll() }, enabled = !isResolving) {
                            Icon(Icons.Default.Refresh, contentDescription = strings.reload, tint = Color.White)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dimens.space16, vertical = dimens.space4)
                ) {
                    JkhxLogoOrFallback(
                        logoUrl = detail.logoUrl,
                        contentDescription = detail.name,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth(0.74f)
                            .heightIn(max = 56.dp),
                        fallback = {
                            Text(
                                text = detail.name,
                                fontSize = 20.sp,
                                lineHeight = 25.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${server.serverName} • ${episode.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = buildList {
                        detail.year?.takeIf { it > 0 }?.let { add(it.toString()) }
                        detail.rating?.takeIf { it > 0.0 }?.let { add("★ ${(kotlin.math.round(it * 10.0) / 10.0)}") }
                        detail.genres.take(2).forEach { if (it.isNotBlank()) add(it) }
                    }.joinToString("  •  ")
                    if (metaLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.subText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                streamsListPanel(false)
            }
        }
    }

    p2pAlertMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { p2pAlertMessage = null },
            title = {
                Text(
                    text = strings.streamP2pServerRequiredTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { p2pAlertMessage = null }) {
                    Text(strings.close)
                }
            }
        )
    }
}

private fun detectBadge(vararg texts: String?): String? {
    val combined = texts.filterNotNull().joinToString(" ").uppercase()
    return when {
        combined.contains("4K") || combined.contains("2160") || combined.contains("UHD") -> "4K"
        combined.contains("1080") || combined.contains("FHD") -> "FHD"
        combined.contains("720") || combined.contains("HD") -> "HD"
        combined.contains("EMBED") || combined.contains("WEB") -> "WEB"
        combined.contains("480") || combined.contains("360") || combined.contains("SD") -> "SD"
        else -> null
    }
}
