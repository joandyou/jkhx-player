package com.jkhx.player.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.ui.components.SharedWelcomeOverlay
import com.jkhx.player.shared.ui.components.glass.FloatingGlassBottomBar
import com.jkhx.player.shared.ui.components.glass.LocalGlassUiEnabled
import com.jkhx.player.shared.ui.i18n.AppLanguage
import com.jkhx.player.shared.ui.i18n.EnglishStrings
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.i18n.VietnameseStrings
import com.jkhx.player.shared.ui.screens.AuxServicesSettingsScreen
import com.jkhx.player.shared.ui.screens.DetailScreen
import com.jkhx.player.shared.ui.screens.HomeScreen
import com.jkhx.player.shared.ui.screens.LibraryScreen
import com.jkhx.player.shared.ui.screens.MovieListScreen
import com.jkhx.player.shared.ui.screens.PersonDetailScreen
import com.jkhx.player.shared.ui.screens.PlayerScreen
import com.jkhx.player.shared.ui.screens.PluginsScreen
import com.jkhx.player.shared.ui.screens.ReaderScreen
import com.jkhx.player.shared.ui.screens.SearchScreen
import com.jkhx.player.shared.ui.screens.SettingsScreen
import com.jkhx.player.shared.ui.screens.SharedStreamOption
import com.jkhx.player.shared.ui.screens.StreamSelectionScreen
import com.jkhx.player.shared.ui.theme.JkhxSharedTheme

enum class JkhxTab {
    HOME,
    SEARCH,
    LIBRARY,
    PLUGINS,
    SETTINGS
}

sealed interface AppRoute {
    data class MovieList(
        val providerId: String,
        val title: String,
        val type: String?,
        val slug: String?
    ) : AppRoute

    data class Detail(
        val providerId: String,
        val slug: String,
        val initialName: String,
        val initialThumb: String?
    ) : AppRoute

    data class PersonDetail(
        val personId: Long?,
        val personName: String,
        val profileUrl: String?
    ) : AppRoute

    data class StreamSelection(
        val providerId: String,
        val detail: MovieDetail,
        val server: EpisodeServer,
        val episode: EpisodeData
    ) : AppRoute

    data class Reader(
        val providerId: String,
        val detail: MovieDetail,
        val server: EpisodeServer,
        val episode: EpisodeData,
        val initialStream: EpisodeStream? = null
    ) : AppRoute

    data class Player(
        val providerId: String,
        val detail: MovieDetail,
        val server: EpisodeServer,
        val episode: EpisodeData,
        val initialStream: SharedStreamOption,
        val allStreams: List<SharedStreamOption>
    ) : AppRoute

    data object AuxServices : AppRoute
    data object Diagnostics : AppRoute
}

@Composable
fun JkhxApp(
    appVersion: String,
    onShareLogs: (String) -> Unit
) {
    val container = remember { JkhxAppContainer.shared }
    val themeMode by container.themeMode.collectAsState()
    val language by container.language.collectAsState()
    val glassUiEnabled by container.glassUiEnabled.collectAsState()

    LaunchedEffect(Unit) {
        container.initializeIfNeeded()
    }

    val strings = when (language) {
        AppLanguage.VI -> VietnameseStrings
        AppLanguage.EN -> EnglishStrings
    }

    var currentTab by remember { mutableStateOf(JkhxTab.HOME) }
    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }
    val routeStack = remember { mutableStateListOf<AppRoute>() }

    fun pushRoute(route: AppRoute) {
        routeStack.add(route)
    }

    fun popRoute() {
        if (routeStack.isNotEmpty()) {
            routeStack.removeAt(routeStack.lastIndex)
        }
    }

    fun openDetail(providerId: String, slug: String, name: String, thumbUrl: String?) {
        pushRoute(AppRoute.Detail(providerId, slug, name, thumbUrl))
    }

    JkhxSharedTheme(themeMode = themeMode) {
        CompositionLocalProvider(
            LocalAppStrings provides strings,
            LocalGlassUiEnabled provides glassUiEnabled
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                val topRoute = routeStack.lastOrNull()
                if (topRoute != null) {
                    when (topRoute) {
                        is AppRoute.AuxServices -> AuxServicesSettingsScreen(
                            container = container,
                            onBack = { popRoute() }
                        )
                        is AppRoute.Diagnostics -> Phase0DiagnosticsApp(
                            appVersion = appVersion,
                            onShareLogs = onShareLogs,
                            onBack = { popRoute() }
                        )
                        is AppRoute.MovieList -> MovieListScreen(
                            container = container,
                            providerId = topRoute.providerId,
                            title = topRoute.title,
                            type = topRoute.type,
                            slug = topRoute.slug,
                            onBack = { popRoute() },
                            onOpenDetail = ::openDetail
                        )
                        is AppRoute.Detail -> DetailScreen(
                            container = container,
                            providerId = topRoute.providerId,
                            slug = topRoute.slug,
                            initialName = topRoute.initialName,
                            initialThumb = topRoute.initialThumb,
                            onBack = { popRoute() },
                            onSelectEpisode = { detail, server, ep ->
                                val isReading = container.pluginManager.isComicProvider(topRoute.providerId) ||
                                    container.pluginManager.isNovelProvider(topRoute.providerId) ||
                                    detail.type == "comic" || detail.type == "novel"
                                if (isReading) {
                                    pushRoute(AppRoute.Reader(topRoute.providerId, detail, server, ep))
                                } else {
                                    pushRoute(AppRoute.StreamSelection(topRoute.providerId, detail, server, ep))
                                }
                            },
                            onPersonClick = { personId, personName, profileUrl ->
                                pushRoute(AppRoute.PersonDetail(personId, personName, profileUrl))
                            }
                        )
                        is AppRoute.PersonDetail -> PersonDetailScreen(
                            container = container,
                            personId = topRoute.personId,
                            personName = topRoute.personName,
                            initialProfileUrl = topRoute.profileUrl,
                            onBack = { popRoute() },
                            onSearchQuery = { query ->
                                pendingSearchQuery = query
                                routeStack.clear()
                                currentTab = JkhxTab.SEARCH
                            }
                        )
                        is AppRoute.StreamSelection -> StreamSelectionScreen(
                            container = container,
                            providerId = topRoute.providerId,
                            detail = topRoute.detail,
                            server = topRoute.server,
                            episode = topRoute.episode,
                            onBack = { popRoute() },
                            onOpenReader = { stream ->
                                if (routeStack.lastOrNull() is AppRoute.StreamSelection) {
                                    routeStack[routeStack.lastIndex] = AppRoute.Reader(
                                        providerId = topRoute.providerId,
                                        detail = topRoute.detail,
                                        server = topRoute.server,
                                        episode = topRoute.episode,
                                        initialStream = stream
                                    )
                                }
                            },
                            onPlayStream = { selected, all ->
                                pushRoute(
                                    AppRoute.Player(
                                        providerId = topRoute.providerId,
                                        detail = topRoute.detail,
                                        server = topRoute.server,
                                        episode = topRoute.episode,
                                        initialStream = selected,
                                        allStreams = all
                                    )
                                )
                            }
                        )
                        is AppRoute.Player -> PlayerScreen(
                            container = container,
                            providerId = topRoute.providerId,
                            detail = topRoute.detail,
                            server = topRoute.server,
                            episode = topRoute.episode,
                            initialStream = topRoute.initialStream,
                            allStreams = topRoute.allStreams,
                            onBack = { popRoute() },
                            onSwitchEpisode = { targetEp ->
                                popRoute()
                                val newStreamRoute = AppRoute.StreamSelection(
                                    providerId = topRoute.providerId,
                                    detail = topRoute.detail,
                                    server = topRoute.server,
                                    episode = targetEp
                                )
                                if (routeStack.lastOrNull() is AppRoute.StreamSelection) {
                                    routeStack[routeStack.lastIndex] = newStreamRoute
                                } else {
                                    pushRoute(newStreamRoute)
                                }
                            }
                        )
                        is AppRoute.Reader -> ReaderScreen(
                            container = container,
                            providerId = topRoute.providerId,
                            detail = topRoute.detail,
                            server = topRoute.server,
                            initialEpisode = topRoute.episode,
                            initialStream = topRoute.initialStream,
                            onBack = { popRoute() }
                        )
                    }
                } else {
                    val navItems: List<Triple<JkhxTab, String, ImageVector>> = listOf(
                        Triple(JkhxTab.HOME, strings.navHome, Icons.Default.Home),
                        Triple(JkhxTab.SEARCH, strings.navSearch, Icons.Default.Search),
                        Triple(JkhxTab.LIBRARY, strings.navLibrary, Icons.Default.Bookmarks),
                        Triple(JkhxTab.PLUGINS, strings.navPlugins, Icons.Default.Extension),
                        Triple(JkhxTab.SETTINGS, strings.navSettings, Icons.Default.Settings)
                    )

                    @Composable
                    fun TabContent(modifier: Modifier = Modifier) {
                        Box(modifier = modifier) {
                            when (currentTab) {
                                JkhxTab.HOME -> HomeScreen(
                                    container = container,
                                    onOpenPluginsTab = { currentTab = JkhxTab.PLUGINS },
                                    onOpenDetail = ::openDetail,
                                    onOpenMovieList = { pid, title, type, slug ->
                                        pushRoute(AppRoute.MovieList(pid, title, type, slug))
                                    }
                                )
                                JkhxTab.SEARCH -> SearchScreen(
                                    container = container,
                                    onOpenDetail = ::openDetail,
                                    initialQuery = pendingSearchQuery,
                                    onInitialQueryConsumed = { pendingSearchQuery = null }
                                )
                                JkhxTab.LIBRARY -> LibraryScreen(
                                    container = container,
                                    onOpenDetail = ::openDetail
                                )
                                JkhxTab.PLUGINS -> PluginsScreen(container = container)
                                JkhxTab.SETTINGS -> SettingsScreen(
                                    container = container,
                                    appVersion = appVersion,
                                    onOpenAuxServices = { pushRoute(AppRoute.AuxServices) },
                                    onOpenDiagnostics = { pushRoute(AppRoute.Diagnostics) }
                                )
                            }
                        }
                    }

                    if (glassUiEnabled) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        ) {
                            TabContent(modifier = Modifier.fillMaxSize())
                            FloatingGlassBottomBar(
                                items = navItems,
                                selected = currentTab,
                                onSelect = { currentTab = it },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    } else {
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            bottomBar = {
                                NavigationBar(
                                    modifier = Modifier.navigationBarsPadding(),
                                    containerColor = MaterialTheme.colorScheme.surface
                                ) {
                                    navItems.forEach { (tab, label, icon) ->
                                        NavigationBarItem(
                                            selected = currentTab == tab,
                                            onClick = { currentTab = tab },
                                            icon = { Icon(icon, contentDescription = label) },
                                            label = { Text(label, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        ) { innerPadding ->
                            TabContent(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = innerPadding.calculateBottomPadding())
                            )
                        }
                    }
                }
                SharedWelcomeOverlay()
                }
            }
        }
    }
}
