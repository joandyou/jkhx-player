package com.jkhx.player.shared.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.ui.i18n.AppLanguage
import com.jkhx.player.shared.ui.i18n.EnglishStrings
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.i18n.VietnameseStrings
import com.jkhx.player.shared.ui.screens.HomeScreen
import com.jkhx.player.shared.ui.screens.PluginsScreen
import com.jkhx.player.shared.ui.screens.SearchScreen
import com.jkhx.player.shared.ui.screens.SettingsScreen
import com.jkhx.player.shared.ui.theme.JkhxSharedTheme

enum class JkhxTab {
    HOME,
    SEARCH,
    PLUGINS,
    SETTINGS
}

@Composable
fun JkhxApp(
    appVersion: String,
    onShareLogs: (String) -> Unit
) {
    val container = remember { JkhxAppContainer.shared }
    val themeMode by container.themeMode.collectAsState()
    val language by container.language.collectAsState()

    LaunchedEffect(Unit) {
        container.initializeIfNeeded()
    }

    val strings = when (language) {
        AppLanguage.VI -> VietnameseStrings
        AppLanguage.EN -> EnglishStrings
    }

    var currentTab by remember { mutableStateOf(JkhxTab.HOME) }
    var showDiagnostics by remember { mutableStateOf(false) }

    JkhxSharedTheme(themeMode = themeMode) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                if (showDiagnostics) {
                    Phase0DiagnosticsApp(
                        appVersion = appVersion,
                        onShareLogs = onShareLogs,
                        onBack = { showDiagnostics = false }
                    )
                } else {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        bottomBar = {
                            NavigationBar(
                                modifier = Modifier.navigationBarsPadding(),
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                val navItems: List<Triple<JkhxTab, String, ImageVector>> = listOf(
                                    Triple(JkhxTab.HOME, strings.navHome, Icons.Default.Home),
                                    Triple(JkhxTab.SEARCH, strings.navSearch, Icons.Default.Search),
                                    Triple(JkhxTab.PLUGINS, strings.navPlugins, Icons.Default.Extension),
                                    Triple(JkhxTab.SETTINGS, strings.navSettings, Icons.Default.Settings)
                                )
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
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                        ) {
                            when (currentTab) {
                                JkhxTab.HOME -> HomeScreen(
                                    container = container,
                                    onOpenPluginsTab = { currentTab = JkhxTab.PLUGINS }
                                )
                                JkhxTab.SEARCH -> SearchScreen(container = container)
                                JkhxTab.PLUGINS -> PluginsScreen(container = container)
                                JkhxTab.SETTINGS -> SettingsScreen(
                                    container = container,
                                    appVersion = appVersion,
                                    onOpenDiagnostics = { showDiagnostics = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
