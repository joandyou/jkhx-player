package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.database.entity.RepositoryEntity
import com.jkhx.player.core.database.entity.StremioAddonEntity
import com.jkhx.player.core.model.PluginManifest
import com.jkhx.player.core.model.RepositoryManifest
import com.jkhx.player.plugin.manager.InstalledPluginRecord
import com.jkhx.player.plugin.manager.PluginManager
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.PluginCategoryAdult
import com.jkhx.player.shared.ui.theme.PluginCategoryComic
import com.jkhx.player.shared.ui.theme.PluginCategoryLive
import com.jkhx.player.shared.ui.theme.PluginCategoryMovie
import com.jkhx.player.shared.ui.theme.PluginCategoryNovel
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import com.jkhx.player.shared.ui.theme.SuccessGreen
import kotlinx.coroutines.launch

@Composable
fun PluginsScreen(
    container: JkhxAppContainer,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val scope = rememberCoroutineScope()
    val pluginManager = container.pluginManager

    val updateCounter by pluginManager.pluginsUpdateCounter.collectAsState()
    var selectedTab by remember { mutableStateOf(0) }
    var repositories by remember { mutableStateOf<List<RepositoryEntity>>(emptyList()) }
    var installedPlugins by remember { mutableStateOf<List<InstalledPluginRecord>>(emptyList()) }
    var stremioAddons by remember { mutableStateOf<List<StremioAddonEntity>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showAddRepoDialog by remember { mutableStateOf(false) }
    var showAddStremioDialog by remember { mutableStateOf(false) }
    var browsingRepo by remember { mutableStateOf<Pair<String, RepositoryManifest>?>(null) }
    var editingDomainPlugin by remember { mutableStateOf<InstalledPluginRecord?>(null) }

    fun refreshAll() {
        scope.launch {
            repositories = pluginManager.getRepositories()
            installedPlugins = pluginManager.getInstalledRecords().filter { !it.manifest.isStremioAddon }
            stremioAddons = pluginManager.getStremioAddons()
        }
    }

    LaunchedEffect(updateCounter) {
        refreshAll()
    }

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
                text = strings.pluginsTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            FilledTonalButton(
                onClick = {
                    if (selectedTab == 0) showAddRepoDialog = true else showAddStremioDialog = true
                },
                shape = ShapeTokens.Button
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(dimens.space6))
                Text(if (selectedTab == 0) strings.addRepository else strings.addStremioAddon)
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(strings.tabJsPlugins) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(strings.tabStremioAddons) }
            )
        }

        if (isBusy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space16, vertical = dimens.space8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space8)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(strings.loading, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
            }
        }

        statusBanner?.let { msg ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space16, vertical = dimens.space8),
                shape = ShapeTokens.Card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.padding(dimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { statusBanner = null }) {
                        Text(strings.close)
                    }
                }
            }
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = dimens.space16, top = dimens.space16, end = dimens.space16, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(dimens.space12)
            ) {
                item {
                    Text(
                        text = strings.repositoriesSection,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (repositories.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = strings.noRepositories,
                            subtitle = strings.addRepoHint,
                            actionLabel = strings.addRepository,
                            onAction = { showAddRepoDialog = true },
                            modifier = Modifier.padding(horizontal = 0.dp)
                        )
                    }
                } else {
                    items(repositories, key = { it.url }) { repo ->
                        RepositoryCard(
                            repo = repo,
                            onBrowse = {
                                scope.launch {
                                    isBusy = true
                                    runCatching { pluginManager.fetchRepository(repo.url) }
                                        .onSuccess { manifest -> browsingRepo = repo.url to manifest }
                                        .onFailure { statusBanner = "${strings.errorPrefix}: ${it.message}" }
                                    isBusy = false
                                }
                            },
                            onRemove = {
                                scope.launch {
                                    pluginManager.removeRepository(repo.url)
                                    refreshAll()
                                }
                            }
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(dimens.space8))
                    Text(
                        text = "${strings.installedPluginsSection} (${installedPlugins.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                if (installedPlugins.isEmpty()) {
                    item {
                        Text(
                            text = strings.noInstalledPlugins,
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.subText
                        )
                    }
                } else {
                    items(installedPlugins, key = { it.manifest.id }) { record ->
                        InstalledPluginCard(
                            record = record,
                            onToggle = { enabled ->
                                scope.launch {
                                    if (enabled) pluginManager.enablePlugin(record.manifest.id)
                                    else pluginManager.disablePlugin(record.manifest.id)
                                    refreshAll()
                                }
                            },
                            onHealthCheck = {
                                scope.launch {
                                    isBusy = true
                                    val res = pluginManager.checkPluginHealth(record.manifest.id)
                                    statusBanner = "${record.manifest.name}: ${res.customMessage ?: res.defaultMessage}"
                                    isBusy = false
                                }
                            },
                            onEditDomain = { editingDomainPlugin = record },
                            onUninstall = {
                                scope.launch {
                                    pluginManager.uninstallPlugin(record.manifest.id)
                                    refreshAll()
                                }
                            }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = dimens.space16, top = dimens.space16, end = dimens.space16, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(dimens.space12)
            ) {
                if (stremioAddons.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = strings.noStremioAddons,
                            subtitle = strings.stremioUrlPlaceholder,
                            actionLabel = strings.addStremioAddon,
                            onAction = { showAddStremioDialog = true },
                            modifier = Modifier.padding(horizontal = 0.dp)
                        )
                    }
                } else {
                    items(stremioAddons, key = { it.url }) { addon ->
                        StremioAddonCard(
                            addon = addon,
                            onToggle = { enabled ->
                                scope.launch {
                                    pluginManager.toggleStremioAddon(addon.url, enabled)
                                    refreshAll()
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    pluginManager.removeStremioAddon(addon.url)
                                    refreshAll()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddRepoDialog) {
        UrlInputDialog(
            title = strings.addRepository,
            hint = strings.addRepoHint,
            placeholder = strings.repoUrlPlaceholder,
            initialValue = "",
            onDismiss = { showAddRepoDialog = false },
            onConfirm = { url ->
                showAddRepoDialog = false
                scope.launch {
                    isBusy = true
                    runCatching { pluginManager.addRepository(url.trim()) }
                        .onSuccess { manifest ->
                            JkhxLogger.info("App", "Added repository ${manifest.name} (${manifest.allScrapers.size} scrapers)")
                            browsingRepo = url.trim() to manifest
                            refreshAll()
                        }
                        .onFailure { err ->
                            statusBanner = "${strings.errorPrefix}: ${err.message}"
                        }
                    isBusy = false
                }
            }
        )
    }

    if (showAddStremioDialog) {
        UrlInputDialog(
            title = strings.addStremioAddon,
            hint = strings.stremioUrlPlaceholder,
            placeholder = strings.stremioUrlPlaceholder,
            initialValue = "",
            onDismiss = { showAddStremioDialog = false },
            onConfirm = { url ->
                showAddStremioDialog = false
                scope.launch {
                    isBusy = true
                    runCatching { pluginManager.installStremioAddon(url.trim()) }
                        .onSuccess { addon ->
                            statusBanner = "${strings.installed}: ${addon.name}"
                            refreshAll()
                        }
                        .onFailure { statusBanner = "${strings.errorPrefix}: ${it.message}" }
                    isBusy = false
                }
            }
        )
    }

    editingDomainPlugin?.let { record ->
        UrlInputDialog(
            title = "${strings.customDomain}: ${record.manifest.name}",
            hint = strings.customDomainHint,
            placeholder = record.manifest.defaultDomain ?: "https://...",
            initialValue = record.customDomain.orEmpty(),
            onDismiss = { editingDomainPlugin = null },
            onConfirm = { domain ->
                editingDomainPlugin = null
                scope.launch {
                    pluginManager.updateCustomDomain(record.manifest.id, domain.trim().takeIf { it.isNotBlank() })
                    refreshAll()
                }
            }
        )
    }

    browsingRepo?.let { (repoUrl, manifest) ->
        RepoBrowserDialog(
            repoUrl = repoUrl,
            manifest = manifest,
            pluginManager = pluginManager,
            onInstallScraper = { scraper ->
                scope.launch {
                    isBusy = true
                    val ok = pluginManager.installScraper(repoUrl, scraper)
                    statusBanner = if (ok) "${strings.installed}: ${scraper.name}" else "${strings.errorPrefix}: ${scraper.name}"
                    refreshAll()
                    isBusy = false
                }
            },
            onDismiss = { browsingRepo = null }
        )
    }
}

@Composable
private fun RepositoryCard(
    repo: RepositoryEntity,
    onBrowse: () -> Unit,
    onRemove: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    Card(
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimens.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space8)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(repo.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    repo.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.subText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(onClick = onBrowse, shape = ShapeTokens.Button) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.fetchRepoPlugins)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun InstalledPluginCard(
    record: InstalledPluginRecord,
    onToggle: (Boolean) -> Unit,
    onHealthCheck: () -> Unit,
    onEditDomain: () -> Unit,
    onUninstall: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val m = record.manifest

    val (catLabel, catColor) = when (m.categoryType) {
        "adult" -> strings.categoryAdult to PluginCategoryAdult
        "live" -> strings.categoryLive to PluginCategoryLive
        "comic" -> strings.categoryComic to PluginCategoryComic
        "novel" -> strings.categoryNovel to PluginCategoryNovel
        else -> strings.categoryMovie to PluginCategoryMovie
    }

    Card(
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimens.space12),
            verticalArrangement = Arrangement.spacedBy(dimens.space8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space10)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(ShapeTokens.SmallPill)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!m.effectiveIconUrl.isNullOrBlank()) {
                        JkhxAsyncImage(
                            url = m.effectiveIconUrl,
                            contentDescription = m.name,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.space6)
                    ) {
                        Text(
                            text = m.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .clip(ShapeTokens.Badge)
                                .background(catColor.copy(alpha = 0.2f))
                                .padding(horizontal = dimens.space6, vertical = dimens.space2)
                        ) {
                            Text(
                                text = catLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = catColor
                            )
                        }
                    }
                    Text(
                        text = "v${m.version} • ${record.customDomain ?: m.defaultDomain.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.subText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(checked = record.isEnabled, onCheckedChange = onToggle)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(dimens.space8)
            ) {
                TextButton(onClick = onHealthCheck) {
                    Icon(Icons.Default.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp), tint = SuccessGreen)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.checkHealth)
                }
                TextButton(onClick = onEditDomain) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.customDomain)
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onUninstall) {
                    Text(strings.uninstall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun StremioAddonCard(
    addon: StremioAddonEntity,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    Card(
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimens.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space10)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(addon.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "v${addon.version} • ${addon.url}",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.subText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(checked = addon.isEnabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun UrlInputDialog(
    title: String,
    hint: String,
    placeholder: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var text by remember(initialValue) { mutableStateOf(initialValue) }

    fun submit() {
        focusManager.clearFocus()
        keyboardController?.hide()
        onConfirm(text)
    }

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus()
            keyboardController?.hide()
            onDismiss()
        },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    })
                },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(hint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { submit() }) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                focusManager.clearFocus()
                keyboardController?.hide()
                onDismiss()
            }) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
private fun RepoBrowserDialog(
    repoUrl: String,
    manifest: RepositoryManifest,
    pluginManager: PluginManager,
    onInstallScraper: (PluginManifest) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val scrapers = manifest.allScrapers

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${manifest.name} (${scrapers.size})") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(dimens.space8)
            ) {
                items(scrapers, key = { it.id }) { scraper ->
                    val isInstalled = pluginManager.isPluginInstalled(scraper.id)
                    val installedVer = pluginManager.getInstalledVersion(scraper.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeTokens.SmallPill)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onInstallScraper(scraper) }
                            .padding(dimens.space10),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(scraper.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "v${scraper.version} • ${scraper.displayTypeLabel}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        val label = when {
                            !isInstalled -> strings.install
                            installedVer != scraper.version -> strings.update
                            else -> strings.installed
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isInstalled && installedVer == scraper.version) SuccessGreen else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.close)
            }
        }
    )
}
