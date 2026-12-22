package com.jkhx.player.core.network

import com.jkhx.player.core.model.PluginNetworkError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

actual class HttpBridgeClient private constructor(
    private val defaultClient: OkHttpClient,
    private val marker: Boolean
) {
    actual constructor() : this(buildDefaultOkHttpClient(), true)

    constructor(defaultClient: OkHttpClient) : this(defaultClient, true)

    actual companion object {
        @Volatile
        var globalProxyProvider: (() -> Proxy?)? = null

        @Volatile
        var globalProxyCredentialsProvider: (() -> Pair<String, String>?)? = null

        @Volatile
        var isGlobalProxyMode: () -> Boolean = { true }

        @Volatile
        var perSourceProxyPolicy: ((sourceId: String) -> Boolean)? = null

        @Volatile
        var proxiedHostMatcher: ((host: String) -> Boolean)? = null

        @Volatile
        var bypassedHostMatcher: ((host: String) -> Boolean)? = null

        fun shouldUseProxyForHost(host: String?): Boolean {
            if (globalProxyProvider?.invoke() == null) return false
            val clean = host?.trim()?.lowercase().orEmpty()
            if (isGlobalProxyMode()) {
                if (clean.isNotBlank() && bypassedHostMatcher?.invoke(clean) == true) return false
                return true
            }
            if (clean.isBlank()) return false
            return proxiedHostMatcher?.invoke(clean) == true
        }

        fun shouldUseProxyForSource(sourceId: String?): Boolean {
            if (globalProxyProvider?.invoke() == null) return false
            if (sourceId.isNullOrBlank()) return isGlobalProxyMode()
            val policy = perSourceProxyPolicy
            return if (policy != null) policy(sourceId) else isGlobalProxyMode()
        }

        @Volatile
        var testProxyCredentialsOverride: Pair<String, String>? = null

        private val proxyChangeListeners = CopyOnWriteArrayList<() -> Unit>()

        fun registerProxyChangeListener(listener: () -> Unit) {
            proxyChangeListeners.add(listener)
        }

        fun resolveActiveProxyCredentials(): Pair<String, String>? {
            return testProxyCredentialsOverride ?: globalProxyCredentialsProvider?.invoke()
        }

        fun buildGlobalProxyAuthenticator(): okhttp3.Authenticator = okhttp3.Authenticator { _, response ->
            if (response.request.header("Proxy-Authorization") != null) return@Authenticator null
            val (user, pass) = resolveActiveProxyCredentials() ?: return@Authenticator null
            if (user.isBlank()) return@Authenticator null
            val credential = okhttp3.Credentials.basic(user, pass)
            response.request.newBuilder()
                .header("Proxy-Authorization", credential)
                .build()
        }

        fun installGlobalSocksAuthenticator() {
            java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                override fun getPasswordAuthentication(): java.net.PasswordAuthentication? {
                    val isProxyRequest = requestorType == RequestorType.PROXY ||
                        requestingProtocol?.startsWith("SOCKS", ignoreCase = true) == true
                    if (!isProxyRequest) return null
                    val (user, pass) = resolveActiveProxyCredentials() ?: return null
                    if (user.isBlank()) return null
                    return java.net.PasswordAuthentication(user, pass.toCharArray())
                }
            })
        }

        actual fun notifyProxyChanged() {
            SmartProxyDns.clearCache()
            proxyChangeListeners.forEach {
                try { it() } catch (_: Exception) {}
            }
        }

        private fun buildDefaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
            })
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .proxySelector(object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> {
                    val proxy = globalProxyProvider?.invoke()
                    return if (proxy != null) listOf(proxy) else listOf(Proxy.NO_PROXY)
                }

                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
            })
            .proxyAuthenticator(buildGlobalProxyAuthenticator())
            .build()

        private val directClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        Dns.SYSTEM.lookup(hostname).sortedBy { it is Inet6Address }
                })
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .proxy(Proxy.NO_PROXY)
                .build()
        }
    }

    private val activeCalls = ConcurrentHashMap<String, ConcurrentHashMap.KeySetView<Call, Boolean>>()

    actual fun cancelCalls(pluginId: String) {
        activeCalls[pluginId]?.forEach { call ->
            try { call.cancel() } catch (_: Exception) {}
        }
        activeCalls.remove(pluginId)
    }

    actual fun cancelAllCalls() {
        activeCalls.values.forEach { set ->
            set.forEach { call ->
                try { call.cancel() } catch (_: Exception) {}
            }
        }
        activeCalls.clear()
    }

    actual suspend fun execute(pluginId: String, request: FetchRequest): FetchResponse = withContext(Dispatchers.IO) {
        val useProxy = shouldUseProxyForSource(pluginId)
        val baseClient = if (useProxy) defaultClient else directClient
        val client = if (request.timeoutMs != 15000L) {
            baseClient.newBuilder()
                .connectTimeout(request.timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(request.timeoutMs, TimeUnit.MILLISECONDS)
                .build()
        } else {
            baseClient
        }

        val requestBuilder = Request.Builder().url(request.url)

        val finalHeaders = request.headers.toMutableMap()
        if (!finalHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            finalHeaders["User-Agent"] = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        }

        finalHeaders.forEach { (key, value) ->
            requestBuilder.header(key, value)
        }

        when (request.method.uppercase()) {
            "GET" -> requestBuilder.get()
            "HEAD" -> requestBuilder.head()
            "POST" -> {
                val contentType = finalHeaders["Content-Type"] ?: "application/json; charset=utf-8"
                val requestBody = (request.body ?: "").toRequestBody(contentType.toMediaTypeOrNull())
                requestBuilder.post(requestBody)
            }
            "PUT" -> {
                val contentType = finalHeaders["Content-Type"] ?: "application/json; charset=utf-8"
                val requestBody = (request.body ?: "").toRequestBody(contentType.toMediaTypeOrNull())
                requestBuilder.put(requestBody)
            }
            "DELETE" -> requestBuilder.delete()
            else -> requestBuilder.get()
        }

        val call = client.newCall(requestBuilder.build())
        val callSet = activeCalls.computeIfAbsent(pluginId) { ConcurrentHashMap.newKeySet() }
        callSet.add(call)

        try {
            val response = call.execute()
            val responseBody = response.body?.string() ?: ""

            val respHeaders = mutableMapOf<String, String>()
            for (i in 0 until response.headers.size) {
                respHeaders[response.headers.name(i).lowercase()] = response.headers.value(i)
            }

            FetchResponse(
                status = response.code,
                ok = response.isSuccessful,
                statusText = response.message,
                headers = respHeaders,
                body = responseBody
            )
        } catch (e: IOException) {
            throw PluginNetworkError(pluginId, request.url, e.message ?: "Unknown IO error", e)
        } finally {
            callSet.remove(call)
        }
    }
}
