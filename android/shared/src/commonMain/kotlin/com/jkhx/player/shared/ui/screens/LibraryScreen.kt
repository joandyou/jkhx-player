package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    container: JkhxAppContainer,
    onOpenDetail: (providerId: String, slug: String, name: String, thumbUrl: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()

    val historyFlow = remember(container.database) { container.database?.historyDao()?.getAllHistory() }
    val favoritesFlow = remember(container.database) { container.database?.favoriteDao()?.getAllFavorites() }
    val historyList by (historyFlow?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val favoritesList by (favoritesFlow?.collectAsState(initial = emptyList()) ?: remember { mutableStateOf(emptyList()) })

    var selectedTab by remember { mutableStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space16, vertical = dimens.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.libraryTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            val hasItems = if (selectedTab == 0) historyList.isNotEmpty() else favoritesList.isNotEmpty()
            if (hasItems) {
                TextButton(
                    onClick = {
                        scope.launch {
                            if (selectedTab == 0) container.database?.historyDao()?.clearAll()
                            else container.database?.favoriteDao()?.clearAll()
                        }
                    }
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.clearAll)
                }
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("${strings.tabHistory} (${historyList.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("${strings.tabFavorites} (${favoritesList.size})") }
            )
        }

        if (selectedTab == 0) {
            if (historyList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(top = dimens.space24),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyStateCard(
                        title = strings.emptyHistoryTitle,
                        subtitle = strings.emptyHistorySubtitle
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = dimens.space16, top = dimens.space16, end = dimens.space16, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(dimens.space10)
                ) {
                    items(historyList, key = { it.id }) { item ->
                        HistoryRowCard(
                            item = item,
                            providerName = container.pluginManager.getPluginName(item.providerId),
                            onClick = {
                                onOpenDetail(item.providerId, item.movieSlug, item.movieName, item.thumbUrl)
                            },
                            onDelete = {
                                scope.launch { container.database?.historyDao()?.delete(item.id) }
                            }
                        )
                    }
                }
            }
        } else {
            if (favoritesList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(top = dimens.space24),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyStateCard(
                        title = strings.emptyFavoritesTitle,
                        subtitle = strings.emptyFavoritesSubtitle
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = dimens.space16, top = dimens.space16, end = dimens.space16, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(dimens.space10)
                ) {
                    items(favoritesList, key = { it.id }) { item ->
                        FavoriteRowCard(
                            item = item,
                            providerName = container.pluginManager.getPluginName(item.providerId),
                            onClick = {
                                onOpenDetail(item.providerId, item.movieSlug, item.movieName, item.thumbUrl)
                            },
                            onDelete = {
                                scope.launch { container.database?.favoriteDao()?.delete(item.id) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRowCard(
    item: HistoryEntity,
    providerName: String,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    Card(
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeTokens.Card)
            .clickable(onClick = onClick)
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
                    .width(64.dp)
                    .aspectRatio(2f / 3f)
                    .clip(ShapeTokens.SmallPill)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(dimens.space4)
            ) {
                Text(
                    text = item.movieName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    providerName.takeIf { it.isNotBlank() },
                    item.lastEpisodeName?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.subText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = semantic.subText)
            }
        }
    }
}

@Composable
private fun FavoriteRowCard(
    item: FavoriteEntity,
    providerName: String,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    Card(
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeTokens.Card)
            .clickable(onClick = onClick)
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
                    .width(64.dp)
                    .aspectRatio(2f / 3f)
                    .clip(ShapeTokens.SmallPill)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(dimens.space4)
            ) {
                Text(
                    text = item.movieName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (providerName.isNotBlank()) {
                    Text(
                        text = providerName,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.subText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = semantic.subText)
            }
        }
    }
}
