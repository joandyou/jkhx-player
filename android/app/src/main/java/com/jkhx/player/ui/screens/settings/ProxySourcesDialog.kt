package com.jkhx.player.ui.screens.settings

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jkhx.player.JkhxApplication
import com.jkhx.player.R
import java.net.URI

private enum class ProxySourceGroup(val labelRes: Int) {
    ALL(R.string.proxy_sources_tab_all),
    STREMIO(R.string.proxy_sources_tab_stremio),
    JSNG(R.string.proxy_sources_tab_jsng),
    CS3(R.string.proxy_sources_tab_cs3)
}

private data class ProxySourceItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val group: ProxySourceGroup
)

@Composable
fun ProxySourcesDialog(
    onDismiss: () -> Unit
) {
    val settingsManager = JkhxApplication.instance.settingsManager
    val isGlobalRouting by settingsManager.isGlobalProxyRouting.collectAsState()
    val proxiedIds by settingsManager.proxiedSourceIds.collectAsState()
    val bypassedIds by settingsManager.bypassedSourceIds.collectAsState()

    var selectedGroup by remember { mutableStateOf(ProxySourceGroup.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val allSources = remember {
        val pluginManager = JkhxApplication.instance.pluginManager
        pluginManager.getInstalledPlugins()
            .filter { !it.id.equals("local", ignoreCase = true) }
            .map { manifest ->
                val group = when {
                    manifest.id.startsWith("stremio_", ignoreCase = true) -> ProxySourceGroup.STREMIO
                    manifest.id.startsWith("cs3_", ignoreCase = true) -> ProxySourceGroup.CS3
                    else -> ProxySourceGroup.JSNG
                }
                val hostHint = runCatching {
                    val u = manifest.repoUrl?.trim().orEmpty()
                    if (u.startsWith("http")) URI(u).host.orEmpty() else ""
                }.getOrDefault("")
                val sub = when {
                    hostHint.isNotBlank() -> hostHint
                    manifest.id.startsWith("stremio_", ignoreCase = true) -> "Stremio Addon"
                    manifest.id.startsWith("cs3_", ignoreCase = true) -> "CloudStream (.cs3)"
                    else -> manifest.id
                }
                ProxySourceItem(
                    id = manifest.id,
                    name = manifest.name.ifBlank { manifest.id },
                    subtitle = sub,
                    group = group
                )
            }
            .sortedWith(compareBy<ProxySourceItem>({ it.group.ordinal }, { it.name.lowercase() }))
    }

    val filteredSources = remember(allSources, selectedGroup, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allSources.filter { item ->
            val matchGroup = selectedGroup == ProxySourceGroup.ALL || item.group == selectedGroup
            val matchQuery = q.isBlank() ||
                item.name.lowercase().contains(q) ||
                item.id.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q)
            matchGroup && matchQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.proxy_sources_dialog_title),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isGlobalRouting) {
                                if (bypassedIds.isEmpty()) {
                                    stringResource(R.string.proxy_sources_summary_global)
                                } else {
                                    stringResource(R.string.proxy_sources_summary_global_except, bypassedIds.size)
                                }
                            } else {
                                stringResource(R.string.proxy_sources_summary_custom, proxiedIds.size)
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = null)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Global mode switch
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { settingsManager.setGlobalProxyRouting(!isGlobalRouting) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.proxy_sources_global_switch_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    if (isGlobalRouting) {
                                        R.string.proxy_sources_global_switch_on_desc
                                    } else {
                                        R.string.proxy_sources_global_switch_off_desc
                                    }
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isGlobalRouting,
                            onCheckedChange = { settingsManager.setGlobalProxyRouting(it) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.proxy_sources_search_hint), fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Group filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProxySourceGroup.entries.forEach { group ->
                        FilterChip(
                            selected = selectedGroup == group,
                            onClick = { selectedGroup = group },
                            label = { Text(stringResource(group.labelRes), fontSize = 12.sp) }
                        )
                    }
                }

                // Bulk actions (available in both global and per-source mode)
                if (filteredSources.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                settingsManager.setSourcesProxyEnabled(filteredSources.map { it.id }, true)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(stringResource(R.string.proxy_sources_enable_all), fontSize = 12.sp)
                        }
                        TextButton(
                            onClick = {
                                settingsManager.setSourcesProxyEnabled(filteredSources.map { it.id }, false)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(stringResource(R.string.proxy_sources_disable_all), fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Installed sources list
                if (filteredSources.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.proxy_sources_empty),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredSources, key = { it.id }) { item ->
                            val isChecked = if (isGlobalRouting) {
                                !bypassedIds.contains(item.id.lowercase())
                            } else {
                                proxiedIds.contains(item.id.lowercase())
                            }
                            val badgeText = when (item.group) {
                                ProxySourceGroup.STREMIO -> "Addon"
                                ProxySourceGroup.JSNG -> "JSNG"
                                ProxySourceGroup.CS3 -> "CS3"
                                ProxySourceGroup.ALL -> ""
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        settingsManager.setSourceProxyEnabled(item.id, !isChecked)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = item.name,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.subtitle,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = isChecked,
                                        onCheckedChange = { enabled ->
                                            settingsManager.setSourceProxyEnabled(item.id, enabled)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.proxy_sources_done_btn), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
