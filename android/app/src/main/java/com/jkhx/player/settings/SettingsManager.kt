package com.jkhx.player.settings

import android.content.Context
import android.content.SharedPreferences
import com.jkhx.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

enum class ProxyType(val key: String, val title: String) {
    SOCKS("socks", "SOCKS5"),
    HTTP("http", "HTTP");

    companion object {
        fun fromKey(key: String?): ProxyType {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: SOCKS
        }
    }
}

enum class AppThemeMode(val key: String, val titleRes: Int) {
    LIGHT("light", R.string.theme_light),
    DARK("dark", R.string.theme_dark),
    NIGHT_BLUE("night_blue", R.string.theme_neon),
    CINEMA_WARM("cinema_warm", R.string.theme_cinema);

    val title: String get() = when (this) {
        LIGHT -> "Sáng"
        DARK -> "Tối"
        NIGHT_BLUE -> "Neon"
        CINEMA_WARM -> "Cinema"
    }

    companion object {
        fun fromKey(key: String?): AppThemeMode {
            return entries.firstOrNull { it.key == key } ?: DARK
        }
    }
}

enum class DeviceDisplayMode(val key: String, val titleRes: Int) {
    MOBILE("mobile", R.string.display_mobile),
    TABLET("tablet", R.string.display_tablet);

    val title: String get() = when (this) {
        MOBILE -> "Điện thoại"
        TABLET -> "Tablet / TV"
    }

    companion object {
        fun fromKey(key: String?): DeviceDisplayMode {
            return entries.firstOrNull { it.key == key } ?: MOBILE
        }
    }
}

enum class AppLanguage(val code: String, val titleRes: Int) {
    VIETNAMESE("vi", R.string.language_vietnamese),
    ENGLISH("en", R.string.language_english);

    val title: String get() = when (this) {
        VIETNAMESE -> "Tiếng Việt"
        ENGLISH -> "English"
    }

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code == code } ?: VIETNAMESE
        }
    }
}

enum class DefaultPlayerMode(val key: String, val titleRes: Int) {
    INTERNAL("internal", R.string.player_mode_internal),
    MPV("mpv", R.string.player_mode_mpv),
    EXTERNAL("external", R.string.player_mode_external),
    ALWAYS_ASK("always_ask", R.string.player_mode_always_ask);

    companion object {
        fun fromKey(key: String?): DefaultPlayerMode {
            return entries.firstOrNull { it.key == key } ?: INTERNAL
        }
    }
}

class SettingsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("jkhx_settings_pref", Context.MODE_PRIVATE)

    val isTvHardware: Boolean = isTvDevice(context)

    private val _isAdultEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_IS_ADULT_ENABLED, false)
    )
    val isAdultEnabled: StateFlow<Boolean> = _isAdultEnabled.asStateFlow()

    fun setAdultEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IS_ADULT_ENABLED, enabled).apply()
        _isAdultEnabled.value = enabled
    }

    private val _isDeveloperLogEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_IS_DEVELOPER_LOG_ENABLED, false)
    )
    val isDeveloperLogEnabled: StateFlow<Boolean> = _isDeveloperLogEnabled.asStateFlow()

    fun setDeveloperLogEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IS_DEVELOPER_LOG_ENABLED, enabled).apply()
        _isDeveloperLogEnabled.value = enabled
    }

    private val _isComicEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_IS_COMIC_ENABLED, true)
    )
    val isComicEnabled: StateFlow<Boolean> = _isComicEnabled.asStateFlow()

    fun setComicEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IS_COMIC_ENABLED, enabled).apply()
        _isComicEnabled.value = enabled
    }

    private val _isNovelEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_IS_NOVEL_ENABLED, true)
    )
    val isNovelEnabled: StateFlow<Boolean> = _isNovelEnabled.asStateFlow()

    fun setNovelEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IS_NOVEL_ENABLED, enabled).apply()
        _isNovelEnabled.value = enabled
    }

    private val _isLiveEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_IS_LIVE_ENABLED, true)
    )
    val isLiveEnabled: StateFlow<Boolean> = _isLiveEnabled.asStateFlow()

    fun setLiveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_IS_LIVE_ENABLED, enabled).apply()
        _isLiveEnabled.value = enabled
    }

    private val _themeMode = MutableStateFlow(
        AppThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.key))
    )
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _themeMode.value = mode
    }

    private val _displayMode = MutableStateFlow(
        DeviceDisplayMode.fromKey(
            prefs.getString(
                KEY_DISPLAY_MODE,
                if (isTvHardware) DeviceDisplayMode.TABLET.key else DeviceDisplayMode.MOBILE.key
            )
        )
    )
    val displayMode: StateFlow<DeviceDisplayMode> = _displayMode.asStateFlow()

    fun setDisplayMode(mode: DeviceDisplayMode) {
        prefs.edit().putString(KEY_DISPLAY_MODE, mode.key).apply()
        _displayMode.value = mode
    }

    private val _language = MutableStateFlow(
        AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.VIETNAMESE.code))
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        _language.value = language
    }

    private val _lastSelectedProvider = MutableStateFlow(
        prefs.getString(KEY_LAST_SELECTED_PROVIDER, null)
    )
    val lastSelectedProvider: StateFlow<String?> = _lastSelectedProvider.asStateFlow()

    fun setLastSelectedProvider(providerId: String?) {
        val clean = providerId?.trim()?.ifBlank { null }
        if (clean != null) {
            prefs.edit().putString(KEY_LAST_SELECTED_PROVIDER, clean).apply()
        } else {
            prefs.edit().remove(KEY_LAST_SELECTED_PROVIDER).apply()
        }
        _lastSelectedProvider.value = clean
    }

    private val _lastSelectedStremioAddonUrl = MutableStateFlow(
        prefs.getString(KEY_LAST_SELECTED_STREMIO_ADDON_URL, null)
    )
    val lastSelectedStremioAddonUrl: StateFlow<String?> = _lastSelectedStremioAddonUrl.asStateFlow()

    fun setLastSelectedStremioAddonUrl(url: String?) {
        prefs.edit().putString(KEY_LAST_SELECTED_STREMIO_ADDON_URL, url).apply()
        _lastSelectedStremioAddonUrl.value = url
    }

    private val _lastSelectedStremioType = MutableStateFlow(
        prefs.getString(KEY_LAST_SELECTED_STREMIO_TYPE, null)
    )
    val lastSelectedStremioType: StateFlow<String?> = _lastSelectedStremioType.asStateFlow()

    fun setLastSelectedStremioType(type: String?) {
        prefs.edit().putString(KEY_LAST_SELECTED_STREMIO_TYPE, type).apply()
        _lastSelectedStremioType.value = type
    }

    private val _lastSelectedStremioCatalogId = MutableStateFlow(
        prefs.getString(KEY_LAST_SELECTED_STREMIO_CATALOG_ID, null)
    )
    val lastSelectedStremioCatalogId: StateFlow<String?> = _lastSelectedStremioCatalogId.asStateFlow()

    fun setLastSelectedStremioCatalogId(catalogId: String?) {
        prefs.edit().putString(KEY_LAST_SELECTED_STREMIO_CATALOG_ID, catalogId).apply()
        _lastSelectedStremioCatalogId.value = catalogId
    }

    private val _lastSelectedStremioFilter = MutableStateFlow(
        prefs.getString(KEY_LAST_SELECTED_STREMIO_FILTER, null)
    )
    val lastSelectedStremioFilter: StateFlow<String?> = _lastSelectedStremioFilter.asStateFlow()

    fun setLastSelectedStremioFilter(filter: String?) {
        prefs.edit().putString(KEY_LAST_SELECTED_STREMIO_FILTER, filter).apply()
        _lastSelectedStremioFilter.value = filter
    }

    fun clearStremioDiscoverSelection() {
        prefs.edit()
            .remove(KEY_LAST_SELECTED_STREMIO_ADDON_URL)
            .remove(KEY_LAST_SELECTED_STREMIO_TYPE)
            .remove(KEY_LAST_SELECTED_STREMIO_CATALOG_ID)
            .remove(KEY_LAST_SELECTED_STREMIO_FILTER)
            .apply()
        _lastSelectedStremioAddonUrl.value = null
        _lastSelectedStremioType.value = null
        _lastSelectedStremioCatalogId.value = null
        _lastSelectedStremioFilter.value = null
    }

    // --- Player Orientation Persistence ---
    private val _isPlayerLandscape = MutableStateFlow(
        prefs.getBoolean(KEY_PLAYER_IS_LANDSCAPE, true)
    )
    val isPlayerLandscape: StateFlow<Boolean> = _isPlayerLandscape.asStateFlow()

    fun setPlayerLandscape(isLandscape: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER_IS_LANDSCAPE, isLandscape).apply()
        _isPlayerLandscape.value = isLandscape
    }

    // --- Default Playback Engine (Nội bộ vs Trình phát ngoài) ---
    private val _defaultPlayerMode = MutableStateFlow(
        DefaultPlayerMode.fromKey(prefs.getString(KEY_DEFAULT_PLAYER_MODE, DefaultPlayerMode.INTERNAL.key))
    )
    val defaultPlayerMode: StateFlow<DefaultPlayerMode> = _defaultPlayerMode.asStateFlow()

    fun setDefaultPlayerMode(mode: DefaultPlayerMode) {
        prefs.edit().putString(KEY_DEFAULT_PLAYER_MODE, mode.key).apply()
        _defaultPlayerMode.value = mode
    }

    // --- MPV Software / Hardware Decoding & Auto Fallback ---
    private val defaultMpvHwdec: String = if (android.os.Build.SUPPORTED_ABIS.firstOrNull() == "x86_64") {
        "software"
    } else {
        "auto_safe"
    }

    private val _mpvHwdecMode = MutableStateFlow(
        prefs.getString(KEY_MPV_HWDEC_MODE, defaultMpvHwdec) ?: defaultMpvHwdec
    )
    val mpvHwdecMode: StateFlow<String> = _mpvHwdecMode.asStateFlow()

    fun setMpvHwdecMode(mode: String) {
        prefs.edit().putString(KEY_MPV_HWDEC_MODE, mode).apply()
        _mpvHwdecMode.value = mode
    }

    private val _autoFallbackToMpv = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_FALLBACK_TO_MPV, true)
    )
    val autoFallbackToMpv: StateFlow<Boolean> = _autoFallbackToMpv.asStateFlow()

    fun setAutoFallbackToMpv(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_FALLBACK_TO_MPV, enabled).apply()
        _autoFallbackToMpv.value = enabled
    }

    // --- Episode / Chapter Sort Order Persistence (Mặc định: true - Mới nhất trước) ---
    private val _isMovieEpisodeSortDescending = MutableStateFlow(
        prefs.getBoolean(KEY_MOVIE_EPISODE_SORT_DESCENDING, true)
    )
    val isMovieEpisodeSortDescending: StateFlow<Boolean> = _isMovieEpisodeSortDescending.asStateFlow()

    fun setMovieEpisodeSortDescending(descending: Boolean) {
        prefs.edit().putBoolean(KEY_MOVIE_EPISODE_SORT_DESCENDING, descending).apply()
        _isMovieEpisodeSortDescending.value = descending
    }

    private val _isComicEpisodeSortDescending = MutableStateFlow(
        prefs.getBoolean(KEY_COMIC_EPISODE_SORT_DESCENDING, true)
    )
    val isComicEpisodeSortDescending: StateFlow<Boolean> = _isComicEpisodeSortDescending.asStateFlow()

    fun setComicEpisodeSortDescending(descending: Boolean) {
        prefs.edit().putBoolean(KEY_COMIC_EPISODE_SORT_DESCENDING, descending).apply()
        _isComicEpisodeSortDescending.value = descending
    }

    // --- Subtitle Appearance Settings ---
    private val _subtitleTextSize = MutableStateFlow(
        prefs.getFloat(KEY_SUBTITLE_TEXT_SIZE, if (isTvHardware) 22f else 20f).let {
            if (it < 16f) (if (isTvHardware) 22f else 20f) else it
        }
    )
    val subtitleTextSize: StateFlow<Float> = _subtitleTextSize.asStateFlow()

    fun setSubtitleTextSize(size: Float) {
        prefs.edit().putFloat(KEY_SUBTITLE_TEXT_SIZE, size).apply()
        _subtitleTextSize.value = size
    }

    private val _subtitleStyleKey = MutableStateFlow(
        prefs.getString(KEY_SUBTITLE_STYLE_KEY, "white_outline") ?: "white_outline"
    )
    val subtitleStyleKey: StateFlow<String> = _subtitleStyleKey.asStateFlow()

    fun setSubtitleStyleKey(key: String) {
        prefs.edit().putString(KEY_SUBTITLE_STYLE_KEY, key).apply()
        _subtitleStyleKey.value = key
    }

    private val _subtitlePositionKey = MutableStateFlow(
        prefs.getString(KEY_SUBTITLE_POSITION_KEY, "bottom") ?: "bottom"
    )
    val subtitlePositionKey: StateFlow<String> = _subtitlePositionKey.asStateFlow()

    fun setSubtitlePositionKey(key: String) {
        prefs.edit().putString(KEY_SUBTITLE_POSITION_KEY, key).apply()
        _subtitlePositionKey.value = key
    }

    // --- Nuvio Subtitle appearance preferences ---
    private val _subtitleIsBold = MutableStateFlow(prefs.getBoolean(KEY_SUBTITLE_IS_BOLD, true))
    val subtitleIsBold: StateFlow<Boolean> = _subtitleIsBold.asStateFlow()

    fun setSubtitleIsBold(bold: Boolean) {
        prefs.edit().putBoolean(KEY_SUBTITLE_IS_BOLD, bold).apply()
        _subtitleIsBold.value = bold
    }

    private val _subtitleTextColor = MutableStateFlow(prefs.getInt(KEY_SUBTITLE_TEXT_COLOR, android.graphics.Color.WHITE))
    val subtitleTextColor: StateFlow<Int> = _subtitleTextColor.asStateFlow()

    fun setSubtitleTextColor(color: Int) {
        prefs.edit().putInt(KEY_SUBTITLE_TEXT_COLOR, color).apply()
        _subtitleTextColor.value = color
    }

    private val _subtitleTextOpacity = MutableStateFlow(prefs.getInt(KEY_SUBTITLE_TEXT_OPACITY, 100))
    val subtitleTextOpacity: StateFlow<Int> = _subtitleTextOpacity.asStateFlow()

    fun setSubtitleTextOpacity(opacity: Int) {
        val clamped = opacity.coerceIn(10, 100)
        prefs.edit().putInt(KEY_SUBTITLE_TEXT_OPACITY, clamped).apply()
        _subtitleTextOpacity.value = clamped
    }

    private val _subtitleIsOutline = MutableStateFlow(prefs.getBoolean(KEY_SUBTITLE_IS_OUTLINE, true))
    val subtitleIsOutline: StateFlow<Boolean> = _subtitleIsOutline.asStateFlow()

    fun setSubtitleIsOutline(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SUBTITLE_IS_OUTLINE, enabled).apply()
        _subtitleIsOutline.value = enabled
    }

    private val _subtitleOutlineColor = MutableStateFlow(prefs.getInt(KEY_SUBTITLE_OUTLINE_COLOR, android.graphics.Color.BLACK))
    val subtitleOutlineColor: StateFlow<Int> = _subtitleOutlineColor.asStateFlow()

    fun setSubtitleOutlineColor(color: Int) {
        prefs.edit().putInt(KEY_SUBTITLE_OUTLINE_COLOR, color).apply()
        _subtitleOutlineColor.value = color
    }

    private val _subtitleBottomMargin = MutableStateFlow(prefs.getInt(KEY_SUBTITLE_BOTTOM_MARGIN, 20))
    val subtitleBottomMargin: StateFlow<Int> = _subtitleBottomMargin.asStateFlow()

    fun setSubtitleBottomMargin(margin: Int) {
        val clamped = margin.coerceIn(0, 100)
        prefs.edit().putInt(KEY_SUBTITLE_BOTTOM_MARGIN, clamped).apply()
        _subtitleBottomMargin.value = clamped
    }

    fun resetSubtitleStyleDefaults() {
        setSubtitleTextSize(20f)
        setSubtitleIsBold(true)
        setSubtitleTextColor(android.graphics.Color.WHITE)
        setSubtitleTextOpacity(100)
        setSubtitleIsOutline(true)
        setSubtitleOutlineColor(android.graphics.Color.BLACK)
        setSubtitleBottomMargin(20)
    }

    // --- TMDB API Key Setting ---
    private val _tmdbApiKey = MutableStateFlow(
        prefs.getString(KEY_TMDB_API_KEY, "") ?: ""
    )
    val tmdbApiKey: StateFlow<String> = _tmdbApiKey.asStateFlow()

    init {
        com.jkhx.player.core.network.tmdb.TmdbConfig.apiKey = _tmdbApiKey.value
    }

    fun setTmdbApiKey(key: String) {
        val cleanKey = key.trim()
        prefs.edit().putString(KEY_TMDB_API_KEY, cleanKey).apply()
        _tmdbApiKey.value = cleanKey
        com.jkhx.player.core.network.tmdb.TmdbConfig.apiKey = cleanKey
    }

    // --- Auxiliary Subtitle & AI Services (OpenSubtitles, SubDL, Gemini AI) ---
    private val _openSubtitlesApiKey = MutableStateFlow(
        prefs.getString(KEY_OPENSUBTITLES_API_KEY, "") ?: ""
    )
    val openSubtitlesApiKey: StateFlow<String> = _openSubtitlesApiKey.asStateFlow()

    fun setOpenSubtitlesApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_OPENSUBTITLES_API_KEY, clean).apply()
        _openSubtitlesApiKey.value = clean
    }

    private val _subdlApiKey = MutableStateFlow(
        prefs.getString(KEY_SUBDL_API_KEY, "") ?: ""
    )
    val subdlApiKey: StateFlow<String> = _subdlApiKey.asStateFlow()

    fun setSubdlApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_SUBDL_API_KEY, clean).apply()
        _subdlApiKey.value = clean
    }

    private val _subsourceApiKey = MutableStateFlow(
        prefs.getString(KEY_SUBSOURCE_API_KEY, "") ?: ""
    )
    val subsourceApiKey: StateFlow<String> = _subsourceApiKey.asStateFlow()

    fun setSubsourceApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_SUBSOURCE_API_KEY, clean).apply()
        _subsourceApiKey.value = clean
    }

    private val _geminiApiKey = MutableStateFlow(
        prefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
    )
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    fun setGeminiApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_GEMINI_API_KEY, clean).apply()
        _geminiApiKey.value = clean
    }

    private val _geminiModel = MutableStateFlow(
        run {
            val saved = prefs.getString(KEY_GEMINI_MODEL, "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
            if (saved.contains("1.5") || saved.contains("2.0") || saved == "gemini-2.5-flash") {
                "gemini-3.5-flash-lite"
            } else {
                saved
            }
        }
    )
    val geminiModel: StateFlow<String> = _geminiModel.asStateFlow()

    fun setGeminiModel(model: String) {
        val clean = model.trim().ifBlank { "gemini-3.5-flash-lite" }
        prefs.edit().putString(KEY_GEMINI_MODEL, clean).apply()
        _geminiModel.value = clean
    }

    private val _autoSearchOnlineSubtitles = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_SEARCH_ONLINE_SUBTITLES, true)
    )
    val autoSearchOnlineSubtitles: StateFlow<Boolean> = _autoSearchOnlineSubtitles.asStateFlow()

    fun setAutoSearchOnlineSubtitles(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SEARCH_ONLINE_SUBTITLES, enabled).apply()
        _autoSearchOnlineSubtitles.value = enabled
    }

    // --- Subtitle Search Languages ---
    private val _subtitleSearchLanguages = MutableStateFlow<Set<String>>(
        prefs.getStringSet(KEY_SUBTITLE_SEARCH_LANGUAGES, setOf("vi", "en"))?.let {
            if (it.isEmpty()) setOf("vi", "en") else (it + "en")
        } ?: setOf("vi", "en")
    )
    val subtitleSearchLanguages: StateFlow<Set<String>> = _subtitleSearchLanguages.asStateFlow()

    fun setSubtitleSearchLanguages(languages: Set<String>) {
        // Luôn đảm bảo Tiếng Anh ("en") có trong danh sách để hỗ trợ Gemini AI dịch
        val finalSet = languages + "en"
        prefs.edit().putStringSet(KEY_SUBTITLE_SEARCH_LANGUAGES, finalSet).apply()
        _subtitleSearchLanguages.value = finalSet
    }

    // --- Custom Proxy Settings (Warp / SOCKS5 / HTTP) ---
    private val _isCustomProxyEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_CUSTOM_PROXY_ENABLED, false)
    )
    val isCustomProxyEnabled: StateFlow<Boolean> = _isCustomProxyEnabled.asStateFlow()

    fun setCustomProxyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_PROXY_ENABLED, enabled).apply()
        _isCustomProxyEnabled.value = enabled
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _customProxyType = MutableStateFlow(
        ProxyType.fromKey(prefs.getString(KEY_CUSTOM_PROXY_TYPE, ProxyType.SOCKS.key))
    )
    val customProxyType: StateFlow<ProxyType> = _customProxyType.asStateFlow()

    fun setCustomProxyType(type: ProxyType) {
        prefs.edit().putString(KEY_CUSTOM_PROXY_TYPE, type.key).apply()
        _customProxyType.value = type
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _customProxyHost = MutableStateFlow(
        prefs.getString(KEY_CUSTOM_PROXY_HOST, "") ?: ""
    )
    val customProxyHost: StateFlow<String> = _customProxyHost.asStateFlow()

    fun sanitizeProxyHost(raw: String): String {
        return raw.trim()
            .replace(Regex("^(https?|socks5|socks)://", RegexOption.IGNORE_CASE), "")
            .trimEnd('/')
            .trim()
    }

    fun setCustomProxyHost(host: String) {
        val clean = sanitizeProxyHost(host)
        prefs.edit().putString(KEY_CUSTOM_PROXY_HOST, clean).apply()
        _customProxyHost.value = clean
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _customProxyPort = MutableStateFlow(
        prefs.getInt(KEY_CUSTOM_PROXY_PORT, 0)
    )
    val customProxyPort: StateFlow<Int> = _customProxyPort.asStateFlow()

    fun setCustomProxyPort(port: Int) {
        prefs.edit().putInt(KEY_CUSTOM_PROXY_PORT, port).apply()
        _customProxyPort.value = port
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _customProxyUsername = MutableStateFlow(
        prefs.getString(KEY_CUSTOM_PROXY_USERNAME, "") ?: ""
    )
    val customProxyUsername: StateFlow<String> = _customProxyUsername.asStateFlow()

    fun setCustomProxyUsername(username: String) {
        val clean = username.trim()
        prefs.edit().putString(KEY_CUSTOM_PROXY_USERNAME, clean).apply()
        _customProxyUsername.value = clean
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _customProxyPassword = MutableStateFlow(
        prefs.getString(KEY_CUSTOM_PROXY_PASSWORD, "") ?: ""
    )
    val customProxyPassword: StateFlow<String> = _customProxyPassword.asStateFlow()

    fun setCustomProxyPassword(password: String) {
        prefs.edit().putString(KEY_CUSTOM_PROXY_PASSWORD, password).apply()
        _customProxyPassword.value = password
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _isGlobalProxyRouting = MutableStateFlow(
        prefs.getBoolean(KEY_CUSTOM_PROXY_GLOBAL_MODE, true)
    )
    val isGlobalProxyRouting: StateFlow<Boolean> = _isGlobalProxyRouting.asStateFlow()

    fun setGlobalProxyRouting(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CUSTOM_PROXY_GLOBAL_MODE, enabled).apply()
        _isGlobalProxyRouting.value = enabled
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    private val _proxiedSourceIds = MutableStateFlow(
        prefs.getStringSet(KEY_CUSTOM_PROXY_SOURCE_IDS, emptySet())?.toSet() ?: emptySet()
    )
    val proxiedSourceIds: StateFlow<Set<String>> = _proxiedSourceIds.asStateFlow()

    private val _bypassedSourceIds = MutableStateFlow(
        prefs.getStringSet(KEY_CUSTOM_PROXY_BYPASSED_SOURCE_IDS, emptySet())?.toSet() ?: emptySet()
    )
    val bypassedSourceIds: StateFlow<Set<String>> = _bypassedSourceIds.asStateFlow()

    fun setSourceProxyEnabled(sourceId: String, enabled: Boolean) {
        val norm = sourceId.trim().lowercase()
        if (norm.isBlank()) return
        if (_isGlobalProxyRouting.value) {
            val updated = _bypassedSourceIds.value.toMutableSet().apply {
                if (enabled) remove(norm) else add(norm)
            }
            prefs.edit().putStringSet(KEY_CUSTOM_PROXY_BYPASSED_SOURCE_IDS, updated).apply()
            _bypassedSourceIds.value = updated
        } else {
            val updated = _proxiedSourceIds.value.toMutableSet().apply {
                if (enabled) add(norm) else remove(norm)
            }
            prefs.edit().putStringSet(KEY_CUSTOM_PROXY_SOURCE_IDS, updated).apply()
            _proxiedSourceIds.value = updated
        }
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    fun setSourcesProxyEnabled(sourceIds: Collection<String>, enabled: Boolean) {
        val norms = sourceIds.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (norms.isEmpty()) return
        if (_isGlobalProxyRouting.value) {
            val updated = _bypassedSourceIds.value.toMutableSet().apply {
                if (enabled) removeAll(norms.toSet()) else addAll(norms)
            }
            prefs.edit().putStringSet(KEY_CUSTOM_PROXY_BYPASSED_SOURCE_IDS, updated).apply()
            _bypassedSourceIds.value = updated
        } else {
            val updated = _proxiedSourceIds.value.toMutableSet().apply {
                if (enabled) addAll(norms) else removeAll(norms.toSet())
            }
            prefs.edit().putStringSet(KEY_CUSTOM_PROXY_SOURCE_IDS, updated).apply()
            _proxiedSourceIds.value = updated
        }
        com.jkhx.player.core.network.HttpBridgeClient.notifyProxyChanged()
    }

    fun shouldProxySource(sourceId: String?): Boolean {
        if (!_isCustomProxyEnabled.value) return false
        val norm = sourceId?.trim()?.lowercase()
        return if (_isGlobalProxyRouting.value) {
            norm.isNullOrBlank() || !_bypassedSourceIds.value.contains(norm)
        } else {
            !norm.isNullOrBlank() && _proxiedSourceIds.value.contains(norm)
        }
    }

    fun getProxy(): Proxy? {
        if (!_isCustomProxyEnabled.value) return null
        val host = sanitizeProxyHost(_customProxyHost.value)
        val port = _customProxyPort.value
        if (host.isBlank() || port <= 0 || port > 65535) return null
        return try {
            val type = if (_customProxyType.value == ProxyType.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS
            Proxy(type, InetSocketAddress.createUnresolved(host, port))
        } catch (_: Exception) {
            null
        }
    }

    fun getProxyCredentials(): Pair<String, String>? {
        if (!_isCustomProxyEnabled.value) return null
        val user = _customProxyUsername.value.trim()
        if (user.isBlank()) return null
        return user to _customProxyPassword.value
    }

    suspend fun testProxyConnection(
        host: String,
        port: Int,
        type: ProxyType,
        username: String = "",
        password: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanHost = sanitizeProxyHost(host)
        if (cleanHost.isBlank()) return@withContext false to "Host/IP không được để trống"
        if (port <= 0 || port > 65535) return@withContext false to "Port không hợp lệ (1-65535)"

        val cleanUser = username.trim()
        val proxyType = if (type == ProxyType.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS
        val proxy = Proxy(proxyType, InetSocketAddress.createUnresolved(cleanHost, port))

        val testClientBuilder = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)

        if (cleanUser.isNotBlank()) {
            testClientBuilder.proxyAuthenticator { _, response ->
                if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                response.request.newBuilder()
                    .header("Proxy-Authorization", okhttp3.Credentials.basic(cleanUser, password))
                    .build()
            }
            if (type == ProxyType.SOCKS) {
                com.jkhx.player.core.network.HttpBridgeClient.installGlobalSocksAuthenticator()
                com.jkhx.player.core.network.HttpBridgeClient.testProxyCredentialsOverride = cleanUser to password
            }
        }

        val testClient = testClientBuilder.build()
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("https://cloudflare.com/cdn-cgi/trace")
                .header("User-Agent", "curl/8.5.0")
                .build()
            testClient.newCall(req).execute().use { resp ->
                val duration = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    val body = resp.body?.string() ?: ""
                    val ip = body.lines().firstOrNull { it.startsWith("ip=") }?.substringAfter("ip=") ?: "OK"
                    val warp = body.lines().firstOrNull { it.startsWith("warp=") }?.substringAfter("warp=")
                    val warpInfo = if (warp == "on") " [WARP ON]" else ""
                    true to "Kết nối thành công (${duration}ms) - IP: $ip$warpInfo"
                } else {
                    false to "Proxy phản hồi HTTP ${resp.code} (${duration}ms)"
                }
            }
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - start
            false to "Lỗi kết nối proxy (${duration}ms): ${e.message ?: "Timeout/Error"}"
        } finally {
            com.jkhx.player.core.network.HttpBridgeClient.testProxyCredentialsOverride = null
        }
    }

    // --- AI TTS / Voiceover Settings ---
    private val _isTtsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_TTS_ENABLED, false)
    )
    val isTtsEnabled: StateFlow<Boolean> = _isTtsEnabled.asStateFlow()

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
        _isTtsEnabled.value = enabled
    }

    private val _ttsEngine = MutableStateFlow(
        prefs.getString(KEY_TTS_ENGINE, "gemini-3.8-flash-tts") ?: "gemini-3.8-flash-tts"
    )
    val ttsEngine: StateFlow<String> = _ttsEngine.asStateFlow()

    fun setTtsEngine(engineId: String) {
        val clean = engineId.trim().ifBlank { "gemini-3.8-flash-tts" }
        prefs.edit().putString(KEY_TTS_ENGINE, clean).apply()
        _ttsEngine.value = clean
    }

    private val _ttsVoice = MutableStateFlow(
        run {
            val raw = prefs.getString(KEY_TTS_VOICE, "bao_nam") ?: "bao_nam"
            com.jkhx.player.core.player.tts.model.TtsVoices.normalizeVoiceId(raw)
        }
    )
    val ttsVoice: StateFlow<String> = _ttsVoice.asStateFlow()

    fun setTtsVoice(voice: String) {
        val clean = com.jkhx.player.core.player.tts.model.TtsVoices.normalizeVoiceId(voice)
        prefs.edit().putString(KEY_TTS_VOICE, clean).apply()
        _ttsVoice.value = clean
    }

    // Tốc độ đọc thuyết minh phim (Movie TTS)
    private val _ttsMovieSpeechRate = MutableStateFlow(
        prefs.getFloat(KEY_TTS_MOVIE_SPEECH_RATE, prefs.getFloat(KEY_TTS_SPEECH_RATE, 1.0f)).coerceIn(0.8f, 1.5f)
    )
    val ttsMovieSpeechRate: StateFlow<Float> = _ttsMovieSpeechRate.asStateFlow()

    fun setTtsMovieSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.8f, 1.5f)
        prefs.edit().putFloat(KEY_TTS_MOVIE_SPEECH_RATE, clamped).apply()
        _ttsMovieSpeechRate.value = clamped
    }

    // Tốc độ đọc tiểu thuyết (Novel TTS)
    private val _ttsNovelSpeechRate = MutableStateFlow(
        prefs.getFloat(KEY_TTS_NOVEL_SPEECH_RATE, prefs.getFloat(KEY_TTS_SPEECH_RATE, 1.0f)).coerceIn(0.8f, 1.5f)
    )
    val ttsNovelSpeechRate: StateFlow<Float> = _ttsNovelSpeechRate.asStateFlow()

    fun setTtsNovelSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.8f, 1.5f)
        prefs.edit().putFloat(KEY_TTS_NOVEL_SPEECH_RATE, clamped).apply()
        _ttsNovelSpeechRate.value = clamped
    }

    // Tương thích ngược: ttsSpeechRate đại diện cho tốc độ thuyết minh phim
    val ttsSpeechRate: StateFlow<Float> get() = ttsMovieSpeechRate

    fun setTtsSpeechRate(rate: Float) {
        setTtsMovieSpeechRate(rate)
    }

    private val _ttsDuckingVolume = MutableStateFlow(
        prefs.getFloat(KEY_TTS_DUCKING_VOLUME, 0.35f)
    )
    val ttsDuckingVolume: StateFlow<Float> = _ttsDuckingVolume.asStateFlow()

    fun setTtsDuckingVolume(vol: Float) {
        val clamped = vol.coerceIn(0.1f, 0.8f)
        prefs.edit().putFloat(KEY_TTS_DUCKING_VOLUME, clamped).apply()
        _ttsDuckingVolume.value = clamped
    }

    private val _ttsApiEndpoint = MutableStateFlow(
        prefs.getString(KEY_TTS_API_ENDPOINT, "") ?: ""
    )
    val ttsApiEndpoint: StateFlow<String> = _ttsApiEndpoint.asStateFlow()

    fun setTtsApiEndpoint(endpoint: String) {
        val clean = endpoint.trim()
        prefs.edit().putString(KEY_TTS_API_ENDPOINT, clean).apply()
        _ttsApiEndpoint.value = clean
    }

    private val _ttsAudioFormat = MutableStateFlow(
        prefs.getString(KEY_TTS_AUDIO_FORMAT, "opus") ?: "opus"
    )
    val ttsAudioFormat: StateFlow<String> = _ttsAudioFormat.asStateFlow()

    fun setTtsAudioFormat(format: String) {
        val clean = format.trim().lowercase().ifBlank { "opus" }
        prefs.edit().putString(KEY_TTS_AUDIO_FORMAT, clean).apply()
        _ttsAudioFormat.value = clean
    }

    private val _ttsApiKey = MutableStateFlow(
        prefs.getString(KEY_TTS_API_KEY, "") ?: ""
    )
    val ttsApiKey: StateFlow<String> = _ttsApiKey.asStateFlow()

    fun setTtsApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_TTS_API_KEY, clean).apply()
        _ttsApiKey.value = clean
    }

    fun getEffectiveTtsApiKey(): String {
        return _ttsApiKey.value.trim()
    }

    private val _novelFontSize = MutableStateFlow(
        prefs.getInt(KEY_NOVEL_FONT_SIZE, 18)
    )
    val novelFontSize: StateFlow<Int> = _novelFontSize.asStateFlow()

    fun setNovelFontSize(size: Int) {
        val clamped = size.coerceIn(12, 36)
        prefs.edit().putInt(KEY_NOVEL_FONT_SIZE, clamped).apply()
        _novelFontSize.value = clamped
    }

    private val _novelThemeIndex = MutableStateFlow(
        prefs.getInt(KEY_NOVEL_THEME_INDEX, 0)
    )
    val novelThemeIndex: StateFlow<Int> = _novelThemeIndex.asStateFlow()

    fun setNovelThemeIndex(index: Int) {
        val clamped = index.coerceIn(0, 2)
        prefs.edit().putInt(KEY_NOVEL_THEME_INDEX, clamped).apply()
        _novelThemeIndex.value = clamped
    }

    companion object {
        private const val KEY_IS_ADULT_ENABLED = "pref_is_adult_enabled"
        private const val KEY_IS_DEVELOPER_LOG_ENABLED = "pref_is_developer_log_enabled"
        private const val KEY_IS_COMIC_ENABLED = "pref_is_comic_enabled"
        private const val KEY_IS_NOVEL_ENABLED = "pref_is_novel_enabled"
        private const val KEY_IS_LIVE_ENABLED = "pref_is_live_enabled"
        private const val KEY_THEME_MODE = "pref_theme_mode"
        private const val KEY_DISPLAY_MODE = "pref_display_mode"
        private const val KEY_LANGUAGE = "pref_app_language"
        private const val KEY_LAST_SELECTED_PROVIDER = "pref_last_selected_provider"
        private const val KEY_LAST_SELECTED_STREMIO_ADDON_URL = "pref_last_selected_stremio_addon_url"
        private const val KEY_LAST_SELECTED_STREMIO_TYPE = "pref_last_selected_stremio_type"
        private const val KEY_LAST_SELECTED_STREMIO_CATALOG_ID = "pref_last_selected_stremio_catalog_id"
        private const val KEY_LAST_SELECTED_STREMIO_FILTER = "pref_last_selected_stremio_filter"
        private const val KEY_PLAYER_IS_LANDSCAPE = "pref_player_is_landscape"
        private const val KEY_DEFAULT_PLAYER_MODE = "pref_default_player_mode"
        private const val KEY_MPV_HWDEC_MODE = "pref_mpv_hwdec_mode"
        private const val KEY_AUTO_FALLBACK_TO_MPV = "pref_auto_fallback_to_mpv"
        private const val KEY_MOVIE_EPISODE_SORT_DESCENDING = "pref_movie_episode_sort_descending"
        private const val KEY_COMIC_EPISODE_SORT_DESCENDING = "pref_comic_episode_sort_descending"
        private const val KEY_NOVEL_EPISODE_SORT_DESCENDING = "pref_novel_episode_sort_descending"
        private const val KEY_NOVEL_FONT_SIZE = "pref_novel_font_size"
        private const val KEY_NOVEL_THEME_INDEX = "pref_novel_theme_index"
        private const val KEY_SUBTITLE_TEXT_SIZE = "pref_subtitle_text_size"
        private const val KEY_SUBTITLE_STYLE_KEY = "pref_subtitle_style_key"
        private const val KEY_SUBTITLE_POSITION_KEY = "pref_subtitle_position_key"
        private const val KEY_SUBTITLE_IS_BOLD = "pref_subtitle_is_bold"
        private const val KEY_SUBTITLE_TEXT_COLOR = "pref_subtitle_text_color"
        private const val KEY_SUBTITLE_TEXT_OPACITY = "pref_subtitle_text_opacity"
        private const val KEY_SUBTITLE_IS_OUTLINE = "pref_subtitle_is_outline"
        private const val KEY_SUBTITLE_OUTLINE_COLOR = "pref_subtitle_outline_color"
        private const val KEY_SUBTITLE_BOTTOM_MARGIN = "pref_subtitle_bottom_margin"
        private const val KEY_TMDB_API_KEY = "pref_tmdb_api_key"
        private const val KEY_OPENSUBTITLES_API_KEY = "pref_opensubtitles_api_key"
        private const val KEY_SUBDL_API_KEY = "pref_subdl_api_key"
        private const val KEY_SUBSOURCE_API_KEY = "pref_subsource_api_key"
        private const val KEY_GEMINI_API_KEY = "pref_gemini_api_key"
        private const val KEY_GEMINI_MODEL = "pref_gemini_model"
        private const val KEY_AUTO_SEARCH_ONLINE_SUBTITLES = "pref_auto_search_online_subtitles"
        private const val KEY_SUBTITLE_SEARCH_LANGUAGES = "pref_subtitle_search_languages"
        private const val KEY_CUSTOM_PROXY_ENABLED = "pref_custom_proxy_enabled"
        private const val KEY_CUSTOM_PROXY_TYPE = "pref_custom_proxy_type"
        private const val KEY_CUSTOM_PROXY_HOST = "pref_custom_proxy_host"
        private const val KEY_CUSTOM_PROXY_PORT = "pref_custom_proxy_port"
        private const val KEY_CUSTOM_PROXY_USERNAME = "pref_custom_proxy_username"
        private const val KEY_CUSTOM_PROXY_PASSWORD = "pref_custom_proxy_password"
        private const val KEY_CUSTOM_PROXY_GLOBAL_MODE = "pref_custom_proxy_global_mode"
        private const val KEY_CUSTOM_PROXY_SOURCE_IDS = "pref_custom_proxy_source_ids"
        private const val KEY_CUSTOM_PROXY_BYPASSED_SOURCE_IDS = "pref_custom_proxy_bypassed_source_ids"
        private const val KEY_GOOGLE_ACCOUNT_EMAIL = "pref_google_account_email"
        private const val KEY_GOOGLE_ACCOUNT_NAME = "pref_google_account_name"
        private const val KEY_GOOGLE_ACCOUNT_PHOTO = "pref_google_account_photo"
        private const val KEY_AUTO_SYNC_ENABLED = "pref_auto_sync_enabled"
        private const val KEY_LAST_SYNC_TIMESTAMP = "pref_last_sync_timestamp"
        private const val KEY_TTS_ENABLED = "pref_tts_enabled"
        private const val KEY_TTS_ENGINE = "pref_tts_engine"
        private const val KEY_TTS_VOICE = "pref_tts_voice"
        private const val KEY_TTS_MOVIE_SPEECH_RATE = "pref_tts_movie_speech_rate"
        private const val KEY_TTS_NOVEL_SPEECH_RATE = "pref_tts_novel_speech_rate"
        private const val KEY_TTS_SPEECH_RATE = "pref_tts_speech_rate"
        private const val KEY_TTS_DUCKING_VOLUME = "pref_tts_ducking_volume"
        private const val KEY_TTS_API_ENDPOINT = "pref_tts_api_endpoint"
        private const val KEY_TTS_API_KEY = "pref_tts_api_key"
        private const val KEY_TTS_AUDIO_FORMAT = "pref_tts_audio_format"
        private const val KEY_STREAM_BADGE_RULES = "pref_stream_badge_rules"
        private const val KEY_STREAM_BADGE_PLACEMENT = "pref_stream_badge_placement"
        private const val KEY_SHOW_STREAM_SIZE_BADGES = "pref_show_stream_size_badges"
        private const val KEY_SHOW_ADDON_ICON = "pref_show_addon_icon"
        private const val KEY_STREMIO_SERVER_CANDIDATES = "pref_stremio_server_candidates"
        private const val KEY_STREMIO_ACTIVE_SERVER_URL = "pref_stremio_active_server_url"
        private const val KEY_STREMIO_CACHE_SIZE = "pref_stremio_cache_size"
        private const val KEY_STREMIO_TORRENT_PROFILE = "pref_stremio_torrent_profile"
        private const val KEY_STREAMING_SERVER_TYPE = "pref_streaming_server_type"
        private const val KEY_TORRENT_STREAMING_ENABLED = "pref_torrent_streaming_enabled"
        private const val KEY_TORR_SERVER_CANDIDATES = "pref_torr_server_candidates"
        private const val KEY_TORR_ACTIVE_SERVER_URL = "pref_torr_active_server_url"

        const val STREAMING_SERVER_STREMIO = "stremio"
        const val STREAMING_SERVER_TORRSERVER = "torrserver"

        val DEFAULT_STREMIO_CANDIDATES = emptyList<String>()
        const val DEFAULT_STREMIO_ACTIVE_SERVER = ""

        @Volatile
        private var instance: SettingsManager? = null

        fun getInstance(context: Context): SettingsManager {
            return instance ?: synchronized(this) {
                instance ?: SettingsManager(context.applicationContext).also { instance = it }
            }
        }

        fun isTvDevice(context: Context): Boolean {
            return try {
                val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
                val isTelevisionMode = uiModeManager?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                val pm = context.packageManager
                val hasLeanback = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
                val hasTelevision = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TELEVISION)
                val hasNoTouchscreen = !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
                isTelevisionMode || hasLeanback || hasTelevision || hasNoTouchscreen
            } catch (_: Exception) {
                false
            }
        }
    }

    private val _googleAccountEmail = MutableStateFlow(
        prefs.getString(KEY_GOOGLE_ACCOUNT_EMAIL, null)
    )
    val googleAccountEmail: StateFlow<String?> = _googleAccountEmail.asStateFlow()

    private val _googleAccountName = MutableStateFlow(
        prefs.getString(KEY_GOOGLE_ACCOUNT_NAME, null)
    )
    val googleAccountName: StateFlow<String?> = _googleAccountName.asStateFlow()

    private val _googleAccountPhoto = MutableStateFlow(
        prefs.getString(KEY_GOOGLE_ACCOUNT_PHOTO, null)
    )
    val googleAccountPhoto: StateFlow<String?> = _googleAccountPhoto.asStateFlow()

    private val _isAutoSyncEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_SYNC_ENABLED, true)
    )
    val isAutoSyncEnabled: StateFlow<Boolean> = _isAutoSyncEnabled.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow(
        prefs.getLong(KEY_LAST_SYNC_TIMESTAMP, 0L)
    )
    val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

    fun setGoogleAccount(email: String?, name: String?, photoUrl: String?) {
        prefs.edit()
            .putString(KEY_GOOGLE_ACCOUNT_EMAIL, email)
            .putString(KEY_GOOGLE_ACCOUNT_NAME, name)
            .putString(KEY_GOOGLE_ACCOUNT_PHOTO, photoUrl)
            .apply()
        _googleAccountEmail.value = email
        _googleAccountName.value = name
        _googleAccountPhoto.value = photoUrl
    }

    fun clearGoogleAccount() {
        setGoogleAccount(null, null, null)
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC_ENABLED, enabled).apply()
        _isAutoSyncEnabled.value = enabled
    }

    fun setLastSyncTimestamp(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_TIMESTAMP, timestamp).apply()
        _lastSyncTimestamp.value = timestamp
    }

    // --- Stream Badges & Fusion Customization ---
    private val _streamBadgeRulesJson = MutableStateFlow(
        prefs.getString(KEY_STREAM_BADGE_RULES, "") ?: ""
    )
    val streamBadgeRulesJson: StateFlow<String> = _streamBadgeRulesJson.asStateFlow()

    fun setStreamBadgeRulesJson(json: String) {
        prefs.edit().putString(KEY_STREAM_BADGE_RULES, json).apply()
        _streamBadgeRulesJson.value = json
    }

    private val _streamBadgePlacement = MutableStateFlow(
        com.jkhx.player.ui.screens.stream.badge.StreamBadgePlacement.fromKey(
            prefs.getString(KEY_STREAM_BADGE_PLACEMENT, "bottom")
        )
    )
    val streamBadgePlacement: StateFlow<com.jkhx.player.ui.screens.stream.badge.StreamBadgePlacement> =
        _streamBadgePlacement.asStateFlow()

    fun setStreamBadgePlacement(placement: com.jkhx.player.ui.screens.stream.badge.StreamBadgePlacement) {
        prefs.edit().putString(KEY_STREAM_BADGE_PLACEMENT, placement.key).apply()
        _streamBadgePlacement.value = placement
    }

    private val _showStreamSizeBadges = MutableStateFlow(
        prefs.getBoolean(KEY_SHOW_STREAM_SIZE_BADGES, true)
    )
    val showStreamSizeBadges: StateFlow<Boolean> = _showStreamSizeBadges.asStateFlow()

    fun setShowStreamSizeBadges(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_STREAM_SIZE_BADGES, enabled).apply()
        _showStreamSizeBadges.value = enabled
    }

    private val _showAddonIcon = MutableStateFlow(
        prefs.getBoolean(KEY_SHOW_ADDON_ICON, true)
    )
    val showAddonIcon: StateFlow<Boolean> = _showAddonIcon.asStateFlow()

    fun setShowAddonIcon(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_ADDON_ICON, enabled).apply()
        _showAddonIcon.value = enabled
    }

    // --- Stremio Streaming Server (P2P Torrent Engine) ---
    private fun decodeServerCandidates(jsonStr: String?): List<String> {
        if (jsonStr.isNullOrBlank()) {
            return emptyList()
        }
        return try {
            val array = org.json.JSONArray(jsonStr)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val item = array.optString(i)?.trim()
                if (!item.isNullOrBlank()) {
                    list.add(item)
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeServerCandidates(list: List<String>): String {
        val array = org.json.JSONArray()
        list.forEach { array.put(it) }
        return array.toString()
    }

    private val _stremioServerCandidates = MutableStateFlow(
        decodeServerCandidates(prefs.getString(KEY_STREMIO_SERVER_CANDIDATES, null))
    )
    val stremioServerCandidates: StateFlow<List<String>> = _stremioServerCandidates.asStateFlow()

    private val _stremioActiveServerUrl = MutableStateFlow(
        prefs.getString(KEY_STREMIO_ACTIVE_SERVER_URL, DEFAULT_STREMIO_ACTIVE_SERVER) ?: DEFAULT_STREMIO_ACTIVE_SERVER
    )
    val stremioActiveServerUrl: StateFlow<String> = _stremioActiveServerUrl.asStateFlow()

    fun setStremioActiveServerUrl(url: String) {
        val clean = url.trim()
        prefs.edit().putString(KEY_STREMIO_ACTIVE_SERVER_URL, clean).apply()
        _stremioActiveServerUrl.value = clean
    }

    fun addStremioServerCandidate(url: String) {
        val clean = if (!url.endsWith("/")) "${url.trim()}/" else url.trim()
        val current = _stremioServerCandidates.value.toMutableList()
        if (!current.any { it.equals(clean, ignoreCase = true) }) {
            current.add(clean)
            prefs.edit().putString(KEY_STREMIO_SERVER_CANDIDATES, encodeServerCandidates(current)).apply()
            _stremioServerCandidates.value = current
            if (_stremioActiveServerUrl.value.isBlank()) {
                setStremioActiveServerUrl(clean)
            }
        }
    }

    fun removeStremioServerCandidate(url: String) {
        val current = _stremioServerCandidates.value.toMutableList()
        current.removeAll { it.equals(url.trim(), ignoreCase = true) }
        prefs.edit().putString(KEY_STREMIO_SERVER_CANDIDATES, encodeServerCandidates(current)).apply()
        _stremioServerCandidates.value = current

        if (_stremioActiveServerUrl.value.equals(url.trim(), ignoreCase = true)) {
            val newActive = current.firstOrNull() ?: ""
            setStremioActiveServerUrl(newActive)
        }
    }

    // Cấu hình Kích thước bộ nhớ đệm (Cache Size) chuẩn Nuvio / Stremio
    private val _stremioCacheSize = MutableStateFlow(
        prefs.getLong(KEY_STREMIO_CACHE_SIZE, 2L * 1024L * 1024L * 1024L).let {
            if (it <= -1L) 2L * 1024L * 1024L * 1024L else it
        }
    )
    val stremioCacheSize: StateFlow<Long> = _stremioCacheSize.asStateFlow()

    fun setStremioCacheSize(bytes: Long) {
        val safeBytes = if (bytes <= -1L) 2L * 1024L * 1024L * 1024L else bytes
        prefs.edit().putLong(KEY_STREMIO_CACHE_SIZE, safeBytes).apply()
        _stremioCacheSize.value = safeBytes
    }

    // Cấu hình Hồ sơ torrent (Torrent Profile) chuẩn Nuvio / Stremio
    private val _stremioTorrentProfile = MutableStateFlow(
        prefs.getString(KEY_STREMIO_TORRENT_PROFILE, "default")?.let {
            if (it.equals("custom", ignoreCase = true)) "default" else it
        } ?: "default"
    )
    val stremioTorrentProfile: StateFlow<String> = _stremioTorrentProfile.asStateFlow()

    fun setStremioTorrentProfile(profile: String) {
        val clean = profile.trim()
        val safeProfile = if (clean.equals("custom", ignoreCase = true)) "default" else clean
        prefs.edit().putString(KEY_STREMIO_TORRENT_PROFILE, safeProfile).apply()
        _stremioTorrentProfile.value = safeProfile
    }

    // ========================================================================
    // CẤU HÌNH LOẠI MÁY CHỦ PHÁT TRỰC TUYẾN & TORRSERVER (HỖ TRỢ BASIC AUTH)
    // ========================================================================
    data class TorrServerConfig(
        val url: String,
        val username: String = "",
        val password: String = ""
    ) {
        fun basicAuthHeader(): String? {
            if (username.isBlank() && password.isBlank()) return null
            val token = android.util.Base64.encodeToString(
                "$username:$password".toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            return "Basic $token"
        }
    }

    private fun decodeTorrServerCandidates(jsonStr: String?): List<TorrServerConfig> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        return try {
            val array = org.json.JSONArray(jsonStr)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val url = obj.optString("url", "").trim()
                if (url.isBlank()) return@mapNotNull null
                TorrServerConfig(
                    url = url,
                    username = obj.optString("username", ""),
                    password = obj.optString("password", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeTorrServerCandidates(list: List<TorrServerConfig>): String {
        val array = org.json.JSONArray()
        list.forEach { cfg ->
            val obj = org.json.JSONObject().apply {
                put("url", cfg.url)
                put("username", cfg.username)
                put("password", cfg.password)
            }
            array.put(obj)
        }
        return array.toString()
    }

    private val _isTorrentStreamingEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_TORRENT_STREAMING_ENABLED, true)
    )
    val isTorrentStreamingEnabled: StateFlow<Boolean> = _isTorrentStreamingEnabled.asStateFlow()

    fun setTorrentStreamingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TORRENT_STREAMING_ENABLED, enabled).apply()
        _isTorrentStreamingEnabled.value = enabled
    }

    private val _streamingServerType = MutableStateFlow(
        prefs.getString(KEY_STREAMING_SERVER_TYPE, STREAMING_SERVER_STREMIO) ?: STREAMING_SERVER_STREMIO
    )
    val streamingServerType: StateFlow<String> = _streamingServerType.asStateFlow()

    fun setStreamingServerType(type: String) {
        val safeType = if (type == STREAMING_SERVER_TORRSERVER) STREAMING_SERVER_TORRSERVER else STREAMING_SERVER_STREMIO
        prefs.edit().putString(KEY_STREAMING_SERVER_TYPE, safeType).apply()
        _streamingServerType.value = safeType
    }

    private val _torrServerCandidates = MutableStateFlow(
        decodeTorrServerCandidates(prefs.getString(KEY_TORR_SERVER_CANDIDATES, null))
    )
    val torrServerCandidates: StateFlow<List<TorrServerConfig>> = _torrServerCandidates.asStateFlow()

    private val _torrActiveServerUrl = MutableStateFlow(
        prefs.getString(KEY_TORR_ACTIVE_SERVER_URL, "") ?: ""
    )
    val torrActiveServerUrl: StateFlow<String> = _torrActiveServerUrl.asStateFlow()

    fun setTorrActiveServerUrl(url: String) {
        val clean = url.trim()
        prefs.edit().putString(KEY_TORR_ACTIVE_SERVER_URL, clean).apply()
        _torrActiveServerUrl.value = clean
    }

    fun getActiveTorrServer(): TorrServerConfig? {
        val active = _torrActiveServerUrl.value.trim().trimEnd('/')
        val list = _torrServerCandidates.value
        if (active.isNotBlank()) {
            list.firstOrNull { it.url.trim().trimEnd('/').equals(active, ignoreCase = true) }?.let { return it }
        }
        return list.firstOrNull()
    }

    fun addTorrServerCandidate(config: TorrServerConfig) {
        val cleanUrl = config.url.trim().trimEnd('/')
        if (cleanUrl.isBlank()) return
        val normalized = config.copy(url = cleanUrl)
        val current = _torrServerCandidates.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.url.trimEnd('/').equals(cleanUrl, ignoreCase = true) }
        if (existingIdx >= 0) {
            current[existingIdx] = normalized
        } else {
            current.add(normalized)
        }
        prefs.edit().putString(KEY_TORR_SERVER_CANDIDATES, encodeTorrServerCandidates(current)).apply()
        _torrServerCandidates.value = current
        if (_torrActiveServerUrl.value.isBlank()) {
            setTorrActiveServerUrl(cleanUrl)
        }
    }

    fun removeTorrServerCandidate(url: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val current = _torrServerCandidates.value.toMutableList()
        current.removeAll { it.url.trimEnd('/').equals(cleanUrl, ignoreCase = true) }
        prefs.edit().putString(KEY_TORR_SERVER_CANDIDATES, encodeTorrServerCandidates(current)).apply()
        _torrServerCandidates.value = current

        if (_torrActiveServerUrl.value.trim().trimEnd('/').equals(cleanUrl, ignoreCase = true)) {
            setTorrActiveServerUrl(current.firstOrNull()?.url ?: "")
        }
    }
}

