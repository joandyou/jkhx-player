package com.jkhx.player.core.network

import io.ktor.client.HttpClient

expect fun createPlatformHttpClient(
    connectTimeoutMs: Long = 15_000L,
    readTimeoutMs: Long = 20_000L,
    useSmartProxyDns: Boolean = false
): HttpClient

expect fun currentPlatformLanguageCode(): String

expect fun currentTimeMillis(): Long

expect class PlatformSynchronizedMap<K, V>() {
    operator fun get(key: K): V?
    operator fun set(key: K, value: V)
    fun remove(key: K): V?
    fun keysSnapshot(): List<K>
    val size: Int
    fun clear()
}
