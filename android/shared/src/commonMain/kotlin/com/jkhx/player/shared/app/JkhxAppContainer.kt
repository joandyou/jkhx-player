package com.jkhx.player.shared.app

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.plugin.manager.PluginManager
import com.jkhx.player.shared.diagnostics.getPlatformDatabase
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.ui.components.initJkhxImageLoader
import com.jkhx.player.shared.ui.i18n.AppLanguage
import com.jkhx.player.shared.ui.theme.SharedThemeMode
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val KEY_THEME_MODE = "jkhx_shared_theme_mode"
private const val KEY_LANGUAGE = "jkhx_shared_language"
private const val KEY_SHOW_ADULT = "jkhx_shared_show_adult"
private const val KEY_ACTIVE_PROVIDER = "jkhx_shared_active_provider"

class JkhxAppContainer private constructor() {

    val database: AppDatabase? = getPlatformDatabase()

    val imageHttpClient: HttpClient = createPlatformHttpClient(
        connectTimeoutMs = 15_000L,
        readTimeoutMs = 20_000L
    )

    val pluginManager: PluginManager = PluginManager(
        pluginDao = database?.pluginDao(),
        repositoryDao = database?.repositoryDao(),
        stremioAddonDao = database?.stremioAddonDao(),
        httpClient = imageHttpClient
    )

    private val initMutex = Mutex()
    private var initialized = false

    private val _themeMode = MutableStateFlow(
        SharedThemeMode.fromId(SettingsStore.getString(KEY_THEME_MODE, SharedThemeMode.DARK.id))
    )
    val themeMode: StateFlow<SharedThemeMode> = _themeMode.asStateFlow()

    private val _language = MutableStateFlow(
        AppLanguage.fromCode(SettingsStore.getString(KEY_LANGUAGE, AppLanguage.VI.code))
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _showAdult = MutableStateFlow(
        SettingsStore.getBoolean(KEY_SHOW_ADULT, false)
    )
    val showAdult: StateFlow<Boolean> = _showAdult.asStateFlow()

    private val _selectedProviderId = MutableStateFlow(
        SettingsStore.getString(KEY_ACTIVE_PROVIDER, "").takeIf { it.isNotBlank() }
    )
    val selectedProviderId: StateFlow<String?> = _selectedProviderId.asStateFlow()

    init {
        initJkhxImageLoader(imageHttpClient)
    }

    suspend fun initializeIfNeeded() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            JkhxLogger.refreshCrashLog()
            JkhxLogger.info("App", "Initializing JkhxAppContainer on ${LogPlatform.platformName()}")
            runCatching {
                pluginManager.loadInstalledPlugins()
                JkhxLogger.info("App", "Loaded ${pluginManager.getInstalledRecords().size} plugins")
            }.onFailure { err ->
                JkhxLogger.error("App", "Failed to load installed plugins: ${err.message}")
            }
            initialized = true
        }
    }

    fun setThemeMode(mode: SharedThemeMode) {
        _themeMode.value = mode
        SettingsStore.putString(KEY_THEME_MODE, mode.id)
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        SettingsStore.putString(KEY_LANGUAGE, language.code)
    }

    fun setShowAdult(show: Boolean) {
        _showAdult.value = show
        SettingsStore.putBoolean(KEY_SHOW_ADULT, show)
    }

    fun setSelectedProviderId(providerId: String?) {
        _selectedProviderId.value = providerId
        SettingsStore.putString(KEY_ACTIVE_PROVIDER, providerId.orEmpty())
    }

    companion object {
        val shared: JkhxAppContainer by lazy { JkhxAppContainer() }
    }
}
