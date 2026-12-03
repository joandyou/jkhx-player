package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.launch

@Composable
fun MovieListScreen(
    container: JkhxAppContainer,
    providerId: String,
    title: String,
    type: String?,
    slug: String?,
    onBack: () -> Unit,
    onOpenDetail: (providerId: String, slug: String, name: String, thumbUrl: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()

    var itemsList by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var currentPage by remember { mutableStateOf(1) }
    var hasNext by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadPage(page: Int, reset: Boolean) {
        scope.launch {
            isLoading = true
            errorMsg = null
            runCatching {
                val plugin = container.pluginManager.getPlugin(providerId)
                    ?: error("Plugin $providerId not loaded")
                plugin.getList(type = type, slug = slug, page = page)
            }.onSuccess { result ->
                val normalized = result.items.map { item ->
                    if (item.providerId.isNullOrBlank()) item.copy(providerId = providerId) else item
                }
                itemsList = if (reset) normalized else (itemsList + normalized).distinctBy { "${it.providerId}:${it.slug}" }
                currentPage = page
                hasNext = result.hasNext
            }.onFailure { err ->
                JkhxLogger.warn("App", "MovieList error: ${err.message}")
                errorMsg = err.message
            }
            isLoading = false
        }
    }

    LaunchedEffect(providerId, type, slug) {
        loadPage(page = 1, reset = true)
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
                .padding(horizontal = dimens.space8, vertical = dimens.space6),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { loadPage(1, reset = true) }, enabled = !isLoading) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = strings.reload)
                }
            }
        }

        if (itemsList.isEmpty() && !isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = dimens.space24),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    title = strings.noFeedTitle,
                    subtitle = errorMsg ?: strings.noFeedSubtitle,
                    actionLabel = strings.reload,
                    onAction = { loadPage(1, reset = true) }
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 115.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(dimens.space16),
                horizontalArrangement = Arrangement.spacedBy(dimens.space12),
                verticalArrangement = Arrangement.spacedBy(dimens.space14)
            ) {
                items(itemsList, key = { "${it.providerId}_${it.slug}_${it.name}" }) { item ->
                    PosterCard(
                        item = item,
                        onClick = {
                            val pid = item.providerId ?: providerId
                            onOpenDetail(pid, item.slug, item.name, item.posterUrl ?: item.thumbUrl)
                        }
                    )
                }

                if (hasNext) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = dimens.space8),
                            contentAlignment = Alignment.Center
                        ) {
                            Button(
                                onClick = { loadPage(currentPage + 1, reset = false) },
                                enabled = !isLoading,
                                shape = ShapeTokens.Button
                            ) {
                                Text(if (isLoading) strings.loading else strings.loadMore)
                            }
                        }
                    }
                } else if (itemsList.isNotEmpty() && !isLoading) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = dimens.space8),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(strings.noMoreItems, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
                        }
                    }
                }
            }
        }
    }
}
