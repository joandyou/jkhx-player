package com.jkhx.player.shared.app

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.core.network.PlatformSynchronizedMap
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.tmdb.TmdbCache
import com.jkhx.player.core.network.tmdb.TmdbConfig
import com.jkhx.player.core.network.tmdb.TmdbRepository
import com.jkhx.player.plugin.manager.PluginManager
import com.jkhx.player.shared.diagnostics.getPlatformDatabase
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import com.jkhx.player.shared.player.SharedSubtitleStyle
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.subtitle.SharedSubtitleService
import com.jkhx.player.shared.sync.SharedGoogleDriveSyncService
import com.jkhx.player.shared.tts.SharedTtsGatewayClient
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
private const val KEY_TORRENT_STREAMING_ENABLED = "jkhx_torrent_streaming_enabled"
private const val KEY_GEMINI_API_KEY = "jkhx_ai_gemini_key"
private const val KEY_GEMINI_MODEL = "jkhx_ai_gemini_model"
private const val KEY_OPENSUBTITLES_KEY = "jkhx_ai_opensubtitles_key"
private const val KEY_SUBDL_KEY = "jkhx_ai_subdl_key"
private const val KEY_VOICEOVER_RATE_X10 = "jkhx_ai_voiceover_rate_x10"
private const val KEY_VOICEOVER_LANG = "jkhx_ai_voiceover_lang"
private const val KEY_VOICEOVER_DUCKING_PCT = "jkhx_ai_voiceover_ducking_pct"
private const val KEY_SUB_SCALE_X10 = "jkhx_player_sub_scale_x10"
private const val KEY_SUB_DELAY_X10 = "jkhx_player_sub_delay_x10"
private const val KEY_SUB_POS = "jkhx_player_sub_pos"
private const val KEY_SUB_BOLD = "jkhx_player_sub_bold"
private const val KEY_SUB_COLOR = "jkhx_player_sub_color"
private const val KEY_SUB_OUTLINE = "jkhx_player_sub_outline"
private const val KEY_SUB_OUTLINE_COLOR = "jkhx_player_sub_outline_color"
private const val KEY_GDRIVE_CLIENT_ID = "jkhx_gdrive_client_id"
private const val KEY_GDRIVE_EMAIL = "jkhx_gdrive_email"
private const val KEY_GDRIVE_ACCESS_TOKEN = "jkhx_gdrive_access_token"
private const val KEY_GDRIVE_REFRESH_TOKEN = "jkhx_gdrive_refresh_token"
private const val KEY_GDRIVE_LAST_SYNC = "jkhx_gdrive_last_sync"
private const val KEY_GLASS_UI_ENABLED = "jkhx_shared_glass_ui"
private const val KEY_STREAMING_ENGINE_MODE = "jkhx_streaming_engine_mode"
private const val KEY_TORRSERVER_URL = "jkhx_torrserver_url"
private const val KEY_TORRSERVER_USER = "jkhx_torrserver_user"
private const val KEY_TORRSERVER_PASS = "jkhx_torrserver_pass"
private const val KEY_STREMIO_SERVER_URL = "jkhx_stremio_server_url"
private const val KEY_TMDB_API_KEY = "jkhx_tmdb_api_key"
private const val KEY_TTS_GATEWAY_ENDPOINT = "jkhx_tts_gateway_endpoint"
private const val KEY_TTS_GATEWAY_API_KEY = "jkhx_tts_gateway_api_key"
private const val KEY_TTS_VOICE_ID = "jkhx_tts_voice_id"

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

    val ttsGatewayClient: SharedTtsGatewayClient = SharedTtsGatewayClient(
        httpClient = imageHttpClient
    )

    val tmdbRepository: TmdbRepository = TmdbRepository(
        client = imageHttpClient
    )

    private val movieDetailCache = PlatformSynchronizedMap<String, Pair<Long, MovieDetail>>()
    private val detailCacheTtlMs = 30L * 60L * 1000L

    fun getCachedMovieDetail(key: String): MovieDetail? {
        val entry = movieDetailCache[key] ?: return null
        return if (currentTimeMillis() - entry.first <= detailCacheTtlMs) {
            entry.second
        } else {
            movieDetailCache.remove(key)
            null
        }
    }

    fun putCachedMovieDetail(key: String, detail: MovieDetail) {
        if (movieDetailCache.size > 150) {
            val keys = movieDetailCache.keysSnapshot()
            var count = 0
            for (k in keys) {
                if (count >= 30) break
                movieDetailCache.remove(k)
                count++
            }
        }
        movieDetailCache[key] = currentTimeMillis() to detail
    }

    fun clearMovieDetailCache() {
        movieDetailCache.clear()
    }

    init {
        TmdbConfig.apiKey = getTmdbApiKey()
    }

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

    private val _glassUiEnabled = MutableStateFlow(
        SettingsStore.getBoolean(KEY_GLASS_UI_ENABLED, true)
    )
    val glassUiEnabled: StateFlow<Boolean> = _glassUiEnabled.asStateFlow()

    init {
        initJkhxImageLoader(imageHttpClient)
        TmdbConfig.appLanguageOverride = if (_language.value == AppLanguage.EN) "en-US" else "vi-VN"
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
        TmdbConfig.appLanguageOverride = if (language == AppLanguage.EN) "en-US" else "vi-VN"
        clearMovieDetailCache()
    }

    fun setShowAdult(show: Boolean) {
        _showAdult.value = show
        SettingsStore.putBoolean(KEY_SHOW_ADULT, show)
    }

    fun setSelectedProviderId(providerId: String?) {
        _selectedProviderId.value = providerId
        SettingsStore.putString(KEY_ACTIVE_PROVIDER, providerId.orEmpty())
    }

    fun setGlassUiEnabled(enabled: Boolean) {
        _glassUiEnabled.value = enabled
        SettingsStore.putBoolean(KEY_GLASS_UI_ENABLED, enabled)
    }

    fun isTorrentStreamingEnabled(): Boolean =
        SettingsStore.getBoolean(KEY_TORRENT_STREAMING_ENABLED, true)
    fun setTorrentStreamingEnabled(enabled: Boolean) =
        SettingsStore.putBoolean(KEY_TORRENT_STREAMING_ENABLED, enabled)

    fun getStreamingEngineMode(): String =
        SettingsStore.getString(KEY_STREAMING_ENGINE_MODE, "torrserver").ifBlank { "torrserver" }
    fun setStreamingEngineMode(mode: String) =
        SettingsStore.putString(KEY_STREAMING_ENGINE_MODE, mode)

    fun getTorrServerUrl(): String = SettingsStore.getString(KEY_TORRSERVER_URL, "")
    fun setTorrServerUrl(url: String) = SettingsStore.putString(KEY_TORRSERVER_URL, url.trim())

    fun getTorrServerUsername(): String = SettingsStore.getString(KEY_TORRSERVER_USER, "")
    fun setTorrServerUsername(user: String) = SettingsStore.putString(KEY_TORRSERVER_USER, user.trim())

    fun getTorrServerPassword(): String = SettingsStore.getString(KEY_TORRSERVER_PASS, "")
    fun setTorrServerPassword(pass: String) = SettingsStore.putString(KEY_TORRSERVER_PASS, pass)

    fun getTorrServerAuthHeader(): String? {
        val user = getTorrServerUsername()
        val pass = getTorrServerPassword()
        if (user.isBlank() && pass.isBlank()) return null
        return "Basic " + encodeBase64("$user:$pass".encodeToByteArray())
    }

    fun getStremioServerUrl(): String = SettingsStore.getString(KEY_STREMIO_SERVER_URL, "")
    fun setStremioServerUrl(url: String) = SettingsStore.putString(KEY_STREMIO_SERVER_URL, url.trim())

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

    fun getVoiceoverLanguage(): String = SettingsStore.getString(KEY_VOICEOVER_LANG, "vi-VN").ifBlank { "vi-VN" }
    fun setVoiceoverLanguage(lang: String) = SettingsStore.putString(KEY_VOICEOVER_LANG, lang.trim().ifBlank { "vi-VN" })

    fun getVoiceoverDuckingPercent(): Int = SettingsStore.getInt(KEY_VOICEOVER_DUCKING_PCT, 35).coerceIn(10, 80)
    fun setVoiceoverDuckingPercent(percent: Int) = SettingsStore.putInt(KEY_VOICEOVER_DUCKING_PCT, percent.coerceIn(10, 80))

    private fun sanitizeToken(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }

    fun getTmdbApiKey(): String = sanitizeToken(SettingsStore.getString(KEY_TMDB_API_KEY, ""))
    fun setTmdbApiKey(key: String) {
        val oldKey = getTmdbApiKey()
        val clean = sanitizeToken(key)
        SettingsStore.putString(KEY_TMDB_API_KEY, clean)
        TmdbConfig.apiKey = clean
        if (clean != oldKey) {
            TmdbCache.clear()
            clearMovieDetailCache()
        }
    }

    fun getTtsGatewayEndpoint(): String = SettingsStore.getString(KEY_TTS_GATEWAY_ENDPOINT, "")
    fun setTtsGatewayEndpoint(url: String) = SettingsStore.putString(KEY_TTS_GATEWAY_ENDPOINT, url.trim())

    fun getTtsGatewayApiKey(): String = SettingsStore.getString(KEY_TTS_GATEWAY_API_KEY, "")
    fun setTtsGatewayApiKey(key: String) = SettingsStore.putString(KEY_TTS_GATEWAY_API_KEY, key.trim())

    fun getTtsVoiceId(): String = SettingsStore.getString(KEY_TTS_VOICE_ID, "bao_nam").ifBlank { "bao_nam" }
    fun setTtsVoiceId(voiceId: String) = SettingsStore.putString(KEY_TTS_VOICE_ID, voiceId.trim().ifBlank { "bao_nam" })

    fun getSubtitleStyle(): SharedSubtitleStyle = SharedSubtitleStyle(
        scale = (SettingsStore.getInt(KEY_SUB_SCALE_X10, 10).coerceIn(6, 18)) / 10.0,
        delaySec = (SettingsStore.getInt(KEY_SUB_DELAY_X10, 0).coerceIn(-100, 100)) / 10.0,
        verticalPos = SettingsStore.getInt(KEY_SUB_POS, 95).coerceIn(50, 100),
        isBold = SettingsStore.getBoolean(KEY_SUB_BOLD, false),
        textColorHex = SettingsStore.getString(KEY_SUB_COLOR, "#FFFFFFFF").ifBlank { "#FFFFFFFF" },
        outlineEnabled = SettingsStore.getBoolean(KEY_SUB_OUTLINE, true),
        outlineColorHex = SettingsStore.getString(KEY_SUB_OUTLINE_COLOR, "#FF000000").ifBlank { "#FF000000" }
    )

    fun setSubtitleStyle(style: SharedSubtitleStyle) {
        SettingsStore.putInt(KEY_SUB_SCALE_X10, ((style.scale * 10.0).toInt()).coerceIn(6, 18))
        SettingsStore.putInt(KEY_SUB_DELAY_X10, ((style.delaySec * 10.0).toInt()).coerceIn(-100, 100))
        SettingsStore.putInt(KEY_SUB_POS, style.verticalPos.coerceIn(50, 100))
        SettingsStore.putBoolean(KEY_SUB_BOLD, style.isBold)
        SettingsStore.putString(KEY_SUB_COLOR, style.textColorHex)
        SettingsStore.putBoolean(KEY_SUB_OUTLINE, style.outlineEnabled)
        SettingsStore.putString(KEY_SUB_OUTLINE_COLOR, style.outlineColorHex)
    }

    fun resetSubtitleStyle(): SharedSubtitleStyle {
        val defaults = SharedSubtitleStyle()
        setSubtitleStyle(defaults)
        return defaults
    }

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

private fun encodeBase64(bytes: ByteArray): String {
    val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
    var i = 0
    while (i < bytes.size) {
        val b0 = bytes[i].toInt() and 0xFF
        val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
        val hasB1 = i + 1 < bytes.size
        val hasB2 = i + 2 < bytes.size
        sb.append(table[b0 ushr 2])
        sb.append(table[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        sb.append(if (hasB1) table[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
        sb.append(if (hasB2) table[b2 and 0x3F] else '=')
        i += 3
    }
    return sb.toString()
}
