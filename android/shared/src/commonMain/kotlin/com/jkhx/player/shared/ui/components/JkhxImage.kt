package com.jkhx.player.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import io.ktor.client.HttpClient
import kotlin.concurrent.Volatile

private const val DEFAULT_MOBILE_UA =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"

@Volatile
private var imageLoaderInitialized = false

/**
 * Registers the Coil 3 SingletonImageLoader exactly once using the shared :core:network HttpClient
 * (which already includes self-signed SSL trust handling on iOS Darwin & mobile User-Agent).
 */
fun initJkhxImageLoader(httpClient: HttpClient) {
    if (imageLoaderInitialized) return
    imageLoaderInitialized = true
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(httpClient = { httpClient }))
                add(SvgDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}

@Composable
fun JkhxAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    referer: String? = null,
    headers: Map<String, String> = emptyMap()
) {
    if (url.isNullOrBlank()) {
        ImageFallbackPlaceholder(modifier)
        return
    }

    val context = LocalPlatformContext.current
    val networkHeaders = NetworkHeaders.Builder().apply {
        var hasUserAgent = false
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            set(k, v)
        }
        if (!hasUserAgent) {
            set("User-Agent", DEFAULT_MOBILE_UA)
        }
        if (!referer.isNullOrBlank() && headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
            set("Referer", referer)
        }
    }.build()

    val request = ImageRequest.Builder(context)
        .data(url)
        .httpHeaders(networkHeaders)
        .crossfade(true)
        .build()

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        loading = {
            Box(modifier = Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant))
        },
        error = {
            ImageFallbackPlaceholder(Modifier.matchParentSize())
        }
    )
}

@Composable
fun JkhxLogoOrFallback(
    logoUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    fallback: @Composable () -> Unit
) {
    val cleanUrl = logoUrl?.trim()?.takeIf { it.isNotBlank() }
    if (cleanUrl == null) {
        fallback()
        return
    }

    val context = LocalPlatformContext.current
    val request = ImageRequest.Builder(context)
        .data(cleanUrl)
        .httpHeaders(NetworkHeaders.Builder().set("User-Agent", DEFAULT_MOBILE_UA).build())
        .crossfade(true)
        .build()

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        alignment = alignment,
        contentScale = ContentScale.Fit,
        loading = { fallback() },
        error = { fallback() }
    )
}

@Composable
private fun ImageFallbackPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        )
    }
}
