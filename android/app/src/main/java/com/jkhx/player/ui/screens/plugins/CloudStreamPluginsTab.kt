package com.jkhx.player.ui.screens.plugins

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jkhx.player.JkhxApplication
import com.jkhx.player.R
import com.jkhx.player.plugin.cloudstream.CloudStreamPluginWrapper
import com.jkhx.player.plugin.cloudstream.Cs3SitePlugin
import com.jkhx.player.plugin.cloudstream.SavedCs3Repo
import com.jkhx.player.plugin.manager.InstalledPluginRecord
import com.jkhx.player.ui.theme.ShapeTokens
import kotlinx.coroutines.launch

/**
 * Nhóm phân loại plugin CloudStream theo tvTypes (giống bộ lọc chip trên app CloudStream)
 */
private enum class Cs3CategoryGroup {
    MOVIE,
    TV_SERIES,
    ANIME,
    CARTOON,
    ASIAN_DRAMA,
    LIVE,
    DOCUMENTARY,
    NSFW,
    OTHERS;

    fun matches(plugin: Cs3SitePlugin): Boolean {
        val types = plugin.tvTypes.orEmpty().map { it.trim().lowercase() }
        if (types.isEmpty()) return this == OTHERS
        return when (this) {
            MOVIE -> types.any { it == "movie" }
            TV_SERIES -> types.any { it == "tvseries" }
            ANIME -> types.any { it == "anime" || it == "animemovie" || it == "ova" }
            CARTOON -> types.any { it == "cartoon" }
            ASIAN_DRAMA -> types.any { it == "asiandrama" }
            LIVE -> types.any { it == "live" }
            DOCUMENTARY -> types.any { it == "documentary" }
            NSFW -> types.any { it == "nsfw" }
            OTHERS -> types.any {
                it !in setOf(
                    "movie", "tvseries", "anime", "animemovie", "ova",
                    "cartoon", "asiandrama", "live", "documentary", "nsfw"
                )
            }
        }
    }

    @Composable
    fun label(): String = when (this) {
        MOVIE -> stringResource(R.string.plugins_cs3_cat_movie)
        TV_SERIES -> stringResource(R.string.plugins_cs3_cat_tvseries)
        ANIME -> stringResource(R.string.plugins_cs3_cat_anime)
        CARTOON -> stringResource(R.string.plugins_cs3_cat_cartoon)
        ASIAN_DRAMA -> stringResource(R.string.plugins_cs3_cat_asian)
        LIVE -> stringResource(R.string.plugins_cs3_cat_live)
        DOCUMENTARY -> stringResource(R.string.plugins_cs3_cat_doc)
        NSFW -> stringResource(R.string.plugins_cs3_cat_nsfw)
        OTHERS -> stringResource(R.string.plugins_cs3_cat_others)
    }
}

@Composable
fun CloudStreamPluginsTab(
    isTablet: Boolean,
    installedRecords: List<InstalledPluginRecord>,
    onOpenAddRepo: () -> Unit,
    onStatusMessage: (String) -> Unit,
    onPluginsChanged: () -> Unit,
    onViewingRepoChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudStreamManager = remember { JkhxApplication.instance.cloudStreamManager }
    val pluginManager = remember { JkhxApplication.instance.pluginManager }

    val repos by cloudStreamManager.repos.collectAsState()
    val installedList by cloudStreamManager.installedPlugins.collectAsState()
    val settingsCapableKeys by cloudStreamManager.settingsCapableKeys.collectAsState()
    val bottomListPadding = if (isTablet) 104.dp else 172.dp

    var selectedRepo by remember { mutableStateOf<SavedCs3Repo?>(null) }
    var repoPlugins by remember { mutableStateOf<List<Cs3SitePlugin>>(emptyList()) }
    var isLoadingPlugins by remember { mutableStateOf(false) }
    var installingName by remember { mutableStateOf<String?>(null) }
    var searchFilter by remember { mutableStateOf("") }
    var selectedGroups by remember { mutableStateOf<Set<Cs3CategoryGroup>>(emptySet()) }

    LaunchedEffect(selectedRepo) {
        onViewingRepoChanged(selectedRepo != null)
    }
    DisposableEffect(Unit) {
        onDispose { onViewingRepoChanged(false) }
    }

    fun loadRepoPlugins(repo: SavedCs3Repo, forceRefresh: Boolean = false) {
        val isSwitchingRepo = selectedRepo?.url != repo.url
        selectedRepo = repo
        if (isSwitchingRepo) {
            searchFilter = ""
            selectedGroups = emptySet()
        }

        // Nạp cache tức thì (RAM / đĩa) để tránh xoay vòng mỗi lần mở lại repo
        val cached = cloudStreamManager.getCachedRepoPlugins(repo.url)
        if (cached.isNotEmpty()) {
            repoPlugins = cached
            if (!forceRefresh) {
                isLoadingPlugins = false
                return
            }
        } else if (isSwitchingRepo) {
            repoPlugins = emptyList()
        }

        isLoadingPlugins = true
        scope.launch {
            val res = cloudStreamManager.fetchRepoPlugins(repo.url, forceRefresh = forceRefresh)
            isLoadingPlugins = false
            if (res.isSuccess) {
                repoPlugins = res.getOrDefault(emptyList())
            } else {
                // Giữ nguyên dữ liệu cache nếu đang có, không xóa trắng màn hình khi lỗi mạng
                onStatusMessage(context.getString(R.string.common_error_prefix, res.exceptionOrNull()?.message ?: ""))
            }
        }
    }

    if (selectedRepo != null) {
        val repo = selectedRepo!!
        val availableGroups = remember(repoPlugins) {
            Cs3CategoryGroup.values().filter { group ->
                repoPlugins.any { group.matches(it) }
            }
        }
        val filteredPlugins = remember(repoPlugins, searchFilter, selectedGroups) {
            val q = searchFilter.trim().lowercase()
            repoPlugins.filter { plugin ->
                val matchSearch = q.isBlank() ||
                    plugin.name.lowercase().contains(q) ||
                    plugin.internalName.lowercase().contains(q) ||
                    (plugin.language?.lowercase()?.contains(q) == true)
                val matchGroup = selectedGroups.isEmpty() || selectedGroups.any { it.matches(plugin) }
                matchSearch && matchGroup
            }
        }

        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedRepo = null }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(repo.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(repo.url, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = { loadRepoPlugins(repo, forceRefresh = true) },
                    enabled = !isLoadingPlugins
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                }
            }

            if (isLoadingPlugins && repoPlugins.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedTextField(
                value = searchFilter,
                onValueChange = { searchFilter = it },
                placeholder = { Text(stringResource(R.string.plugins_cs3_search_hint), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchFilter.isNotEmpty()) {
                        IconButton(onClick = { searchFilter = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = ShapeTokens.Button,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )

            // Dải chip tab con phân loại nhóm plugin .cs3 (bật/tắt nhiều nhóm giống app CloudStream)
            if (availableGroups.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableGroups.forEach { group ->
                        val isActive = group in selectedGroups
                        Surface(
                            onClick = {
                                selectedGroups = if (isActive) selectedGroups - group else selectedGroups + group
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                            )
                        ) {
                            Text(
                                text = group.label(),
                                fontSize = 12.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (isLoadingPlugins && repoPlugins.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val installedMapByName = remember(installedList) {
                    installedList.associateBy { it.internalName.lowercase() }
                }
                val recordEnabledById = remember(installedRecords) {
                    installedRecords.associate { it.manifest.id to it.isEnabled }
                }
                val supportedPlugins = remember(repoPlugins) { repoPlugins.filterNot { it.isUtilityPlugin } }
                val downloadedCount = remember(supportedPlugins, installedMapByName, recordEnabledById) {
                    supportedPlugins.count { sp ->
                        val inst = installedMapByName[sp.internalName.lowercase()]
                        if (inst == null) false
                        else recordEnabledById[CloudStreamPluginWrapper.makePluginId(inst.internalName)] ?: inst.isEnabled
                    }
                }
                val disabledCount = remember(supportedPlugins, installedMapByName, recordEnabledById) {
                    supportedPlugins.count { sp ->
                        val inst = installedMapByName[sp.internalName.lowercase()]
                        if (inst == null) false
                        else !(recordEnabledById[CloudStreamPluginWrapper.makePluginId(inst.internalName)] ?: inst.isEnabled)
                    }
                }
                val notDownloadedCount = (supportedPlugins.size - downloadedCount - disabledCount).coerceAtLeast(0)

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = bottomListPadding)
                ) {
                    if (supportedPlugins.isNotEmpty()) {
                        item(key = "cs3_repo_summary") {
                            RepoSummaryBar(
                                title = stringResource(R.string.plugins_summary_title),
                                primaryLabel = stringResource(R.string.plugins_summary_downloaded),
                                primaryCount = downloadedCount,
                                secondaryLabel = stringResource(R.string.plugins_summary_disabled),
                                secondaryCount = disabledCount,
                                tertiaryLabel = stringResource(R.string.plugins_summary_not_downloaded),
                                tertiaryCount = notDownloadedCount,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }

                    items(filteredPlugins, key = { it.internalName }) { sitePlugin ->
                        val installed = installedList.firstOrNull {
                            it.internalName.equals(sitePlugin.internalName, ignoreCase = true)
                        }
                        val isBusy = installingName == sitePlugin.internalName
                        val hasSettings = installed != null &&
                            settingsCapableKeys.contains(sitePlugin.internalName.trim().lowercase())

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = sitePlugin.iconUrl,
                                    contentDescription = sitePlugin.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = sitePlugin.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val lang = sitePlugin.language
                                        if (!lang.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = lang.uppercase(),
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Text(
                                        text = "v${sitePlugin.version} • ${(sitePlugin.tvTypes ?: emptyList()).joinToString(", ").ifBlank { "Movie" }}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                if (sitePlugin.isUtilityPlugin) {
                                    Text(
                                        text = stringResource(R.string.plugins_cs3_unsupported),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else if (installed != null && installed.version >= sitePlugin.version) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (hasSettings) {
                                            IconButton(
                                                onClick = {
                                                    val res = cloudStreamManager.openPluginSettings(sitePlugin.internalName, context)
                                                    if (res.isFailure) {
                                                        onStatusMessage(context.getString(R.string.common_error_prefix, res.exceptionOrNull()?.message ?: ""))
                                                    }
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Tune,
                                                    contentDescription = stringResource(R.string.plugins_cs3_settings_desc),
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val removedIds = cloudStreamManager.uninstallPlugin(sitePlugin.internalName)
                                                removedIds.forEach { pluginManager.unregisterExternalPlugin(it) }
                                                onPluginsChanged()
                                                onStatusMessage(context.getString(R.string.plugins_uninstalled_toast, sitePlugin.name))
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(stringResource(R.string.plugins_cs3_remove_btn), fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            installingName = sitePlugin.internalName
                                            scope.launch {
                                                val res = cloudStreamManager.installPlugin(repo.url, sitePlugin)
                                                installingName = null
                                                if (res.isSuccess) {
                                                    res.getOrDefault(emptyList()).forEach { (manifest, wrapper) ->
                                                        pluginManager.registerExternalPlugin(manifest, wrapper, true)
                                                    }
                                                    onPluginsChanged()
                                                    onStatusMessage(context.getString(R.string.plugins_cs3_installed_toast, sitePlugin.name))
                                                } else {
                                                    onStatusMessage(context.getString(R.string.common_error_prefix, res.exceptionOrNull()?.message ?: ""))
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (installed != null) stringResource(R.string.plugins_cs3_update_btn)
                                            else stringResource(R.string.plugins_cs3_install_btn),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else if (repos.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.plugins_cs3_empty_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(R.string.plugins_cs3_empty_desc),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onOpenAddRepo) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.plugins_cs3_add_repo_btn))
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomListPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(repos, key = { it.url }) { repo ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth().clickable { loadRepoPlugins(repo, forceRefresh = false) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = repo.iconUrl,
                            contentDescription = repo.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(repo.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                text = repo.url,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                try {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Repo URL", repo.url))
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_SUBJECT, repo.name)
                                        putExtra(android.content.Intent.EXTRA_TEXT, repo.url)
                                    }
                                    context.startActivity(android.content.Intent.createChooser(shareIntent, context.getString(R.string.plugins_repo_share)))
                                    android.widget.Toast.makeText(context, context.getString(R.string.plugins_repo_shared_toast), android.widget.Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    onStatusMessage(context.getString(R.string.common_error_prefix, e.message ?: ""))
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = stringResource(R.string.plugins_repo_share),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { cloudStreamManager.removeRepository(repo.url) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color.Red.copy(alpha = 0.75f))
                        }
                    }
                }
            }
        }
    }
}
