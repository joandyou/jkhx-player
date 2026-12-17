package com.jkhx.player.core.network.tmdb

import com.jkhx.player.core.network.currentPlatformLanguageCode
import com.jkhx.player.core.network.encodeUrlComponent
import kotlin.concurrent.Volatile

object TmdbConfig {
    const val DEFAULT_API_KEY = ""

    @Volatile
    var apiKey: String = DEFAULT_API_KEY

    @Volatile
    var appLanguageOverride: String? = null

    fun hasApiKey(): Boolean = apiKey.trim().isNotEmpty()

    const val TMDB_API_BASE = "https://api.themoviedb.org/3"
    const val TMDB_IMAGE_BASE = "https://image.tmdb.org/t/p"

    /**
     * Tự động lấy ngôn ngữ hiện tại của App (ưu tiên ngôn ngữ chọn trong App, fallback vi-VN / en-US)
     */
    fun getAppLanguage(): String {
        val override = appLanguageOverride?.trim()
        if (!override.isNullOrBlank()) return override
        val lang = currentPlatformLanguageCode()
        return when {
            lang.startsWith("vi") -> "vi-VN"
            lang.startsWith("en") -> "en-US"
            else -> "vi-VN"
        }
    }

    /**
     * Tạo URL gọi trực tiếp TMDB API (hệ thống tự điều hướng qua SOCKS5 / HTTP Proxy nếu được cấu hình trong Cài đặt)
     */
    fun buildApiUrl(endpoint: String, params: Map<String, String> = emptyMap()): String {
        val activeKey = apiKey.trim().ifBlank { DEFAULT_API_KEY }
        val queryBuilder = StringBuilder("api_key=$activeKey")
        params.forEach { (key, value) ->
            queryBuilder.append("&")
                .append(key)
                .append("=")
                .append(encodeUrlComponent(value))
        }
        return "$TMDB_API_BASE/$endpoint?$queryBuilder"
    }

    fun proxiedApiUrl(endpoint: String, params: Map<String, String> = emptyMap()): String {
        return buildApiUrl(endpoint, params)
    }

    fun imageUrl(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$TMDB_IMAGE_BASE/$size$cleanPath"
    }

    fun proxiedImageUrl(path: String?, size: String = "original"): String? {
        return imageUrl(path, size)
    }
}
