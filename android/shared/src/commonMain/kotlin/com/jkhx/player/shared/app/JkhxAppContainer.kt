package com.jkhx.player.shared.app

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.plugin.manager.PluginManager
import com.jkhx.player.shared.diagnostics.getPlatformDatabase
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.subtitle.SharedSubtitleService
import com.jkhx.player.shared.sync.SharedGoogleDriveSyncService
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
private const val KEY_GEMINI_API_KEY = "jkhx_ai_gemini_key"
private const val KEY_GEMINI_MODEL = "jkhx_ai_gemini_model"
private const val KEY_OPENSUBTITLES_KEY = "jkhx_ai_opensubtitles_key"
private const val KEY_SUBDL_KEY = "jkhx_ai_subdl_key"
private const val KEY_VOICEOVER_RATE_X10 = "jkhx_ai_voiceover_rate_x10"
private const val KEY_GDRIVE_CLIENT_ID = "jkhx_gdrive_client_id"
private const val KEY_GDRIVE_EMAIL = "jkhx_gdrive_email"
private const val KEY_GDRIVE_ACCESS_TOKEN = "jkhx_gdrive_access_token"
private const val KEY_GDRIVE_REFRESH_TOKEN = "jkhx_gdrive_refresh_token"
private const val KEY_GDRIVE_LAST_SYNC = "jkhx_gdrive_last_sync"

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

    val subtitleService: SharedSubtitleService = SharedSubtitleService(
        httpClient = imageHttpClient,
        pluginManager = pluginManager
    )

    val driveSyncService: SharedGoogleDriveSyncService = SharedGoogleDriveSyncService(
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

    fun getGeminiApiKey(): String = SettingsStore.getString(KEY_GEMINI_API_KEY, "")
    fun setGeminiApiKey(key: String) = SettingsStore.putString(KEY_GEMINI_API_KEY, key.trim())

    fun getGeminiModel(): String = SettingsStore.getString(KEY_GEMINI_MODEL, "gemini-2.0-flash").ifBlank { "gemini-2.0-flash" }
    fun setGeminiModel(model: String) = SettingsStore.putString(KEY_GEMINI_MODEL, model.trim().ifBlank { "gemini-2.0-flash" })

    fun getOpenSubtitlesApiKey(): String = SettingsStore.getString(KEY_OPENSUBTITLES_KEY, "")
    fun setOpenSubtitlesApiKey(key: String) = SettingsStore.putString(KEY_OPENSUBTITLES_KEY, key.trim())

    fun getSubdlApiKey(): String = SettingsStore.getString(KEY_SUBDL_KEY, "")
    fun setSubdlApiKey(key: String) = SettingsStore.putString(KEY_SUBDL_KEY, key.trim())

    fun getVoiceoverRate(): Double = (SettingsStore.getInt(KEY_VOICEOVER_RATE_X10, 11).coerceIn(5, 20)) / 10.0
    fun setVoiceoverRate(rate: Double) = SettingsStore.putInt(KEY_VOICEOVER_RATE_X10, ((rate * 10.0).toInt()).coerceIn(5, 20))

    fun getGoogleClientId(): String = SettingsStore.getString(KEY_GDRIVE_CLIENT_ID, "")
    fun setGoogleClientId(id: String) = SettingsStore.putString(KEY_GDRIVE_CLIENT_ID, id.trim())

    fun getGoogleEmail(): String = SettingsStore.getString(KEY_GDRIVE_EMAIL, "")
    fun getGoogleAccessToken(): String = SettingsStore.getString(KEY_GDRIVE_ACCESS_TOKEN, "")
    fun getGoogleRefreshToken(): String = SettingsStore.getString(KEY_GDRIVE_REFRESH_TOKEN, "")
    fun getLastSyncSummary(): String = SettingsStore.getString(KEY_GDRIVE_LAST_SYNC, "")
    fun setLastSyncSummary(msg: String) = SettingsStore.putString(KEY_GDRIVE_LAST_SYNC, msg)

    fun saveGoogleAuth(email: String, accessToken: String, refreshToken: String) {
        SettingsStore.putString(KEY_GDRIVE_EMAIL, email)
        SettingsStore.putString(KEY_GDRIVE_ACCESS_TOKEN, accessToken)
        if (refreshToken.isNotBlank()) {
            SettingsStore.putString(KEY_GDRIVE_REFRESH_TOKEN, refreshToken)
        }
    }

    fun updateGoogleAccessToken(token: String) {
        SettingsStore.putString(KEY_GDRIVE_ACCESS_TOKEN, token)
    }

    fun signOutGoogle() {
        SettingsStore.remove(KEY_GDRIVE_EMAIL)
        SettingsStore.remove(KEY_GDRIVE_ACCESS_TOKEN)
        SettingsStore.remove(KEY_GDRIVE_REFRESH_TOKEN)
        SettingsStore.remove(KEY_GDRIVE_LAST_SYNC)
    }

    companion object {
        val shared: JkhxAppContainer by lazy { JkhxAppContainer() }
    }
}
