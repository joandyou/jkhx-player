package com.jkhx.player.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.Foundation.NSLock
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.credentialForTrust
import platform.Foundation.preferredLanguages
import platform.Foundation.serverTrust
import platform.Foundation.timeIntervalSince1970

@OptIn(ExperimentalForeignApi::class)
actual fun createPlatformHttpClient(
    connectTimeoutMs: Long,
    readTimeoutMs: Long,
    useSmartProxyDns: Boolean
): HttpClient {
    return HttpClient(Darwin) {
        followRedirects = true
        install(HttpTimeout) {
            connectTimeoutMillis = connectTimeoutMs
            requestTimeoutMillis = readTimeoutMs
            socketTimeoutMillis = readTimeoutMs
        }
        engine {
            configureSession {
                timeoutIntervalForRequest = connectTimeoutMs.toDouble() / 1000.0
                timeoutIntervalForResource = readTimeoutMs.toDouble() / 1000.0
            }
            handleChallenge { _, _, challenge, completionHandler ->
                if (challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust) {
                    val trust = challenge.protectionSpace.serverTrust
                    if (trust != null) {
                        completionHandler(
                            NSURLSessionAuthChallengeUseCredential,
                            NSURLCredential.credentialForTrust(trust)
                        )
                    } else {
                        completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
                    }
                } else {
                    completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
                }
            }
        }
    }
}

actual fun currentPlatformLanguageCode(): String {
    val first = NSLocale.preferredLanguages.firstOrNull() as? String ?: "vi"
    return first.substringBefore('-').substringBefore('_').lowercase()
}

actual fun currentTimeMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual class PlatformSynchronizedMap<K, V> {
    private val lock = NSLock()
    private val map = LinkedHashMap<K, V>()

    actual operator fun get(key: K): V? {
        lock.lock()
        return try {
            map[key]
        } finally {
            lock.unlock()
        }
    }

    actual operator fun set(key: K, value: V) {
        lock.lock()
        try {
            map[key] = value
        } finally {
            lock.unlock()
        }
    }

    actual fun remove(key: K): V? {
        lock.lock()
        return try {
            map.remove(key)
        } finally {
            lock.unlock()
        }
    }

    actual fun keysSnapshot(): List<K> {
        lock.lock()
        return try {
            map.keys.toList()
        } finally {
            lock.unlock()
        }
    }

    actual val size: Int
        get() {
            lock.lock()
            return try {
                map.size
            } finally {
                lock.unlock()
            }
        }

    actual fun clear() {
        lock.lock()
        try {
            map.clear()
        } finally {
            lock.unlock()
        }
    }
}
