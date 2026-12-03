package com.jkhx.player.plugin.runtime

import com.jkhx.player.plugin.api.PluginStorage

interface PlatformWebviewSniffer {
    suspend fun sniff(
        url: String,
        injectJs: String,
        timeoutMs: Long = 10000L,
        headers: Map<String, String> = emptyMap()
    ): String?
}

expect fun createDefaultPluginStorage(): PluginStorage

expect fun createDefaultWebviewSniffer(): PlatformWebviewSniffer?

expect fun showPlatformToast(message: String, isLong: Boolean)
