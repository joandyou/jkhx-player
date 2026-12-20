package com.lagradost.cloudstream3.network

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.nicehttp.requestCreator
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.net.URI
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Triển khai WebViewResolver bản Android thật cho các plugin CloudStream (.cs3) như AllShorts,
 * thay thế bản JVM stub của library-jvm (vốn bỏ qua WebView / ném NotImplementedError).
 */
class WebViewResolver(
    val interceptUrl: Regex,
    val additionalUrls: List<Regex> = emptyList(),
    val userAgent: String? = USER_AGENT,
    val useOkhttp: Boolean = true,
    val script: String? = null,
    val scriptCallback: ((String) -> Unit)? = null,
    val timeout: Long = DEFAULT_TIMEOUT
) : Interceptor {

    companion object {
        const val DEFAULT_TIMEOUT: Long = 60_000L
        var webViewUserAgent: String? = null
        private const val TAG = "Cs3WebViewResolver"

        @JvmName("getWebViewUserAgent1")
        fun getWebViewUserAgent(): String? {
            if (webViewUserAgent != null) return webViewUserAgent
            val ctx = CloudStreamApp.context ?: return USER_AGENT
            if (Looper.myLooper() == Looper.getMainLooper()) {
                return runCatching {
                    WebView(ctx).also {
                        webViewUserAgent = it.settings.userAgentString
                        it.destroy()
                    }
                    webViewUserAgent
                }.getOrDefault(USER_AGENT)
            }
            var ua: String? = null
            val latch = java.util.concurrent.CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                runCatching {
                    val wv = WebView(ctx)
                    ua = wv.settings.userAgentString
                    webViewUserAgent = ua
                    wv.destroy()
                }
                latch.countDown()
            }
            runCatching { latch.await(3, java.util.concurrent.TimeUnit.SECONDS) }
            return ua ?: USER_AGENT
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return runBlocking {
            val fixedRequest = resolveUsingWebView(request).first
            chain.proceed(fixedRequest ?: request)
        }
    }

    suspend fun resolveUsingWebView(
        url: String,
        referer: String? = null,
        method: String = "GET",
        requestCallBack: (Request) -> Boolean = { false }
    ): Pair<Request?, List<Request>> =
        resolveUsingWebView(url, referer, emptyMap(), method, requestCallBack)

    suspend fun resolveUsingWebView(
        url: String,
        referer: String? = null,
        headers: Map<String, String> = emptyMap(),
        method: String = "GET",
        requestCallBack: (Request) -> Boolean = { false }
    ): Pair<Request?, List<Request>> {
        return try {
            resolveUsingWebView(
                requestCreator(method, url, referer = referer, headers = headers),
                requestCallBack
            )
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Illegal URL in resolveUsingWebView: $url", e)
            null to emptyList()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolveUsingWebView(
        request: Request,
        requestCallBack: (Request) -> Boolean = { false }
    ): Pair<Request?, List<Request>> {
        val ctx = CloudStreamApp.context
        if (ctx == null) {
            Log.e(TAG, "No context available for WebViewResolver")
            return null to emptyList()
        }

        val url = request.url.toString()
        val headersMap = request.headers.toMap()
        val mainHandler = Handler(Looper.getMainLooper())
        Log.i(TAG, "Initial WebView request: $url")

        var webView: WebView? = null
        val shouldExit = AtomicBoolean(false)
        val fixedRequest = AtomicReference<Request?>(null)
        val extraRequestList = Collections.synchronizedList(mutableListOf<Request>())

        fun destroyWebView() {
            shouldExit.set(true)
            mainHandler.post {
                runCatching {
                    webView?.stopLoading()
                    webView?.loadUrl("about:blank")
                    webView?.destroy()
                }
                webView = null
            }
        }

        val blacklistedFiles = listOf(
            ".jpg", ".png", ".webp", ".mpg", ".mpeg", ".jpeg", ".webm", ".mp4",
            ".mp3", ".gifv", ".flv", ".asf", ".mov", ".mng", ".mkv", ".ogg",
            ".avi", ".wav", ".woff2", ".woff", ".ttf", ".css", ".vtt", ".srt",
            ".ts", ".gif", "wss://"
        )

        mainHandler.post {
            try {
                val wv = WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewUserAgent = settings.userAgentString
                    if (userAgent != null) {
                        settings.userAgentString = userAgent
                    }
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                    }
                }
                webView = wv

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        req: WebResourceRequest
                    ): WebResourceResponse? {
                        val webViewUrl = req.url.toString()

                        if (script != null) {
                            mainHandler.post {
                                runCatching {
                                    view.evaluateJavascript(script) { value ->
                                        runCatching { scriptCallback?.invoke(value) }
                                    }
                                }
                            }
                        }

                        if (interceptUrl.containsMatchIn(webViewUrl)) {
                            val reqObj = req.toOkHttpRequest()?.also {
                                runCatching { requestCallBack(it) }
                            }
                            fixedRequest.set(reqObj)
                            Log.i(TAG, "Intercepted target URL: $webViewUrl")
                            destroyWebView()
                            return null
                        }

                        if (additionalUrls.any { it.containsMatchIn(webViewUrl) }) {
                            req.toOkHttpRequest()?.let { matched ->
                                extraRequestList.add(matched)
                                if (runCatching { requestCallBack(matched) }.getOrDefault(false)) {
                                    destroyWebView()
                                }
                            }
                        }

                        val pathLower = runCatching { URI(webViewUrl).path?.lowercase().orEmpty() }.getOrDefault(webViewUrl.lowercase())
                        return try {
                            when {
                                blacklistedFiles.any { pathLower.contains(it) } || webViewUrl.endsWith("/favicon.ico") ->
                                    WebResourceResponse("image/png", null, null)

                                webViewUrl.contains("recaptcha") || webViewUrl.contains("/cdn-cgi/") ->
                                    super.shouldInterceptRequest(view, req)

                                useOkhttp && req.method.equals("GET", ignoreCase = true) ->
                                    runBlocking {
                                        app.get(webViewUrl, headers = req.requestHeaders).okhttpResponse.toWebResourceResponse()
                                    }

                                useOkhttp && req.method.equals("POST", ignoreCase = true) ->
                                    runBlocking {
                                        app.post(webViewUrl, headers = req.requestHeaders).okhttpResponse.toWebResourceResponse()
                                    }

                                else -> super.shouldInterceptRequest(view, req)
                            }
                        } catch (_: Throwable) {
                            null
                        }
                    }

                    @SuppressLint("WebViewClientOnReceivedSslError")
                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        handler?.proceed()
                    }
                }

                wv.loadUrl(url, headersMap)
            } catch (t: Throwable) {
                Log.e(TAG, "Error creating WebView in WebViewResolver", t)
                shouldExit.set(true)
            }
        }

        val effectiveTimeout = timeout.coerceIn(5_000L, 45_000L)
        val stepMs = 100L
        var elapsed = 0L
        while (elapsed < effectiveTimeout && !shouldExit.get()) {
            if (fixedRequest.get() != null) break
            delay(stepMs)
            elapsed += stepMs
        }

        if (!shouldExit.get()) {
            Log.i(TAG, "WebView timeout after ${effectiveTimeout / 1000}s for $url")
            destroyWebView()
        }

        return fixedRequest.get() to extraRequestList.toList()
    }
}

private fun WebResourceRequest.toOkHttpRequest(): Request? {
    return runCatching {
        requestCreator(
            this.method,
            this.url.toString(),
            this.requestHeaders
        )
    }.getOrNull()
}

private fun Response.toWebResourceResponse(): WebResourceResponse {
    val contentTypeValue = this.header("Content-Type")
    val typeRegex = Regex("""(.*);(?:.*charset=(.*)(?:|;)|)""")
    return if (contentTypeValue != null) {
        val found = typeRegex.find(contentTypeValue)
        val contentType = found?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null } ?: contentTypeValue
        val charset = found?.groupValues?.getOrNull(2)?.trim()?.ifBlank { null }
        WebResourceResponse(contentType, charset, this.body?.byteStream())
    } else {
        WebResourceResponse("application/octet-stream", null, this.body?.byteStream())
    }
}
