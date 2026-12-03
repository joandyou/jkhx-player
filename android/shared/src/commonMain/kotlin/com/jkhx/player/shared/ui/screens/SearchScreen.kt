package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.PosterCard
import com.jkhx.player.shared.ui.components.SectionHeader
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    container: JkhxAppContainer,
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
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var groupedResults by remember { mutableStateOf<Map<String, List<MovieItem>>>(emptyMap()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var previewItem by remember { mutableStateOf<MovieItem?>(null) }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun executeSearch() {
        val trimmed = query.trim()
        dismissKeyboard()
        if (trimmed.isBlank()) return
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
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = dimens.space16, vertical = dimens.space12)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space8)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.searchPlaceholder) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = null)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { executeSearch() }),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { executeSearch() },
                shape = ShapeTokens.Button,
                modifier = Modifier.height(dimens.buttonHeightMedium)
            ) {
                Text(strings.searchAction)
            }
        }

        if (isSearching) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space16, vertical = dimens.space10),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space8)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(strings.loading, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
            }
        }

        Spacer(modifier = Modifier.height(dimens.space12))

        when {
            !hasSearched -> {
                EmptyStateCard(
                    title = strings.searchEmptyTitle,
                    subtitle = strings.searchEmptySubtitle
                )
            }
            !isSearching && groupedResults.isEmpty() -> {
                EmptyStateCard(
                    title = strings.searchNoResultsTitle,
                    subtitle = strings.searchNoResultsSubtitle
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = dimens.space24),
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
                                            previewItem = item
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

    previewItem?.let { item ->
        MoviePreviewDialog(
            item = item,
            providerName = item.providerId?.let { pluginManager.getPluginName(it) },
            onDismiss = { previewItem = null }
        )
    }
}
