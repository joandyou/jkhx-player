package com.jkhx.player.core.network.tmdb

import com.jkhx.player.core.network.PlatformSynchronizedMap

/**
 * Bộ nhớ đệm In-Memory cho dữ liệu TMDB
 * Tránh lặp lại network request qua Proxy khi chuyển tab, cuộn phim hoặc quay lại màn hình
 */
object TmdbCache {
    private val memoryCache = PlatformSynchronizedMap<String, TmdbDetailResponse>()
    private val seasonCache = PlatformSynchronizedMap<String, TmdbSeasonResponse>()
    private val searchIdCache = PlatformSynchronizedMap<String, Long>()

    fun get(key: String): TmdbDetailResponse? = memoryCache[key]

    fun put(key: String, response: TmdbDetailResponse) {
        if (memoryCache.size > 300) {
            val keys = memoryCache.keysSnapshot()
            var count = 0
            for (k in keys) {
                if (count >= 50) break
                memoryCache.remove(k)
                count++
            }
        }
        memoryCache[key] = response
    }

    fun getSeason(key: String): TmdbSeasonResponse? = seasonCache[key]

    fun putSeason(key: String, response: TmdbSeasonResponse) {
        if (seasonCache.size > 200) {
            val keys = seasonCache.keysSnapshot()
            var count = 0
            for (k in keys) {
                if (count >= 30) break
                seasonCache.remove(k)
                count++
            }
        }
        seasonCache[key] = response
    }

    fun getSearchId(key: String): Long? = searchIdCache[key]

    fun putSearchId(key: String, idOrNegativeOne: Long) {
        if (searchIdCache.size > 500) {
            val keys = searchIdCache.keysSnapshot()
            var count = 0
            for (k in keys) {
                if (count >= 80) break
                searchIdCache.remove(k)
                count++
            }
        }
        searchIdCache[key] = idOrNegativeOne
    }

    fun clear() {
        memoryCache.clear()
        seasonCache.clear()
        searchIdCache.clear()
    }
}
