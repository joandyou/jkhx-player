package com.jkhx.player.core.network

import com.jkhx.player.core.model.PluginNetworkError
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.headers
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import platform.Foundation.NSLock

actual class HttpBridgeClient actual constructor() {
    actual companion object {
        actual fun notifyProxyChanged() {
            // Darwin NSURLSession picks up system/proxy state per connection.
        }
    }

    private val client: HttpClient = createPlatformHttpClient(15_000L, 20_000L, useSmartProxyDns = false)
    private val jobsLock = NSLock()
    private val activeJobs = mutableMapOf<String, MutableSet<Job>>()

    actual fun cancelCalls(pluginId: String) {
        val jobs = jobsLock.withLock {
            activeJobs.remove(pluginId)?.toList().orEmpty()
        }
        jobs.forEach { it.cancel() }
    }

    actual fun cancelAllCalls() {
        val jobs = jobsLock.withLock {
            val all = activeJobs.values.flatten()
            activeJobs.clear()
            all
        }
        jobs.forEach { it.cancel() }
    }

    actual suspend fun execute(pluginId: String, request: FetchRequest): FetchResponse = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        if (job != null) {
            jobsLock.withLock {
                activeJobs.getOrPut(pluginId) { mutableSetOf() }.add(job)
            }
        }

        try {
            val finalHeaders = request.headers.toMutableMap()
            if (!finalHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                finalHeaders["User-Agent"] = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
            }

            val httpMethod = when (request.method.uppercase()) {
                "GET" -> HttpMethod.Get
                "HEAD" -> HttpMethod.Head
                "POST" -> HttpMethod.Post
                "PUT" -> HttpMethod.Put
                "DELETE" -> HttpMethod.Delete
                else -> HttpMethod.Get
            }

            val response = client.request(request.url) {
                method = httpMethod
                timeout {
                    connectTimeoutMillis = request.timeoutMs
                    requestTimeoutMillis = request.timeoutMs
                    socketTimeoutMillis = request.timeoutMs
                }
                headers {
                    finalHeaders.forEach { (k, v) ->
                        if (!k.equals("Content-Type", ignoreCase = true)) {
                            append(k, v)
                        }
                    }
                }
                if (httpMethod == HttpMethod.Post || httpMethod == HttpMethod.Put) {
                    val ctRaw = finalHeaders.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                        ?: "application/json; charset=utf-8"
                    val parsedCt = runCatching { ContentType.parse(ctRaw) }.getOrDefault(ContentType.Application.Json)
                    contentType(parsedCt)
                    setBody(request.body ?: "")
                }
            }

            val bodyText = response.bodyAsText()
            val respHeaders = mutableMapOf<String, String>()
            response.headers.entries().forEach { (k, values) ->
                respHeaders[k.lowercase()] = values.lastOrNull() ?: ""
            }

            FetchResponse(
                status = response.status.value,
                ok = response.status.isSuccess(),
                statusText = response.status.description,
                headers = respHeaders,
                body = bodyText
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw PluginNetworkError(pluginId, request.url, e.message ?: "Unknown network error", e)
        } finally {
            if (job != null) {
                jobsLock.withLock {
                    activeJobs[pluginId]?.remove(job)
                }
            }
        }
    }

    private inline fun <T> NSLock.withLock(block: () -> T): T {
        lock()
        return try {
            block()
        } finally {
            unlock()
        }
    }
}
