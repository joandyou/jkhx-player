package com.jkhx.player.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

actual fun createPlatformHttpClient(
    connectTimeoutMs: Long,
    readTimeoutMs: Long,
    useSmartProxyDns: Boolean
): HttpClient {
    val okHttpBuilder = OkHttpClient.Builder()
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .proxySelector(object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> {
                val proxy = HttpBridgeClient.globalProxyProvider?.invoke()
                val shouldProxy = proxy != null && HttpBridgeClient.shouldUseProxyForHost(uri?.host)
                return if (shouldProxy) listOf(proxy!!) else listOf(Proxy.NO_PROXY)
            }

            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
        })
        .proxyAuthenticator(HttpBridgeClient.buildGlobalProxyAuthenticator())

    if (useSmartProxyDns) {
        okHttpBuilder.dns(SmartProxyDns)
    } else {
        okHttpBuilder.dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
        })
    }

    val okClient = okHttpBuilder.build()
    if (useSmartProxyDns) {
        HttpBridgeClient.registerProxyChangeListener {
            okClient.connectionPool.evictAll()
        }
    }

    return createKtorClientFromOkHttp(okClient)
}

fun createKtorClientFromOkHttp(okHttpClient: OkHttpClient): HttpClient {
    return HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient
        }
        followRedirects = true
    }
}

actual fun currentPlatformLanguageCode(): String =
    Locale.getDefault().language.lowercase()

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual class PlatformSynchronizedMap<K, V> {
    private val map = ConcurrentHashMap<K, V>()

    actual operator fun get(key: K): V? = map[key]

    actual operator fun set(key: K, value: V) {
        map[key] = value
    }

    actual fun remove(key: K): V? = map.remove(key)

    actual fun keysSnapshot(): List<K> = map.keys.toList()

    actual val size: Int
        get() = map.size

    actual fun clear() {
        map.clear()
    }
}
