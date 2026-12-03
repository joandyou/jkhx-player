package com.jkhx.player.plugin.runtime

import com.jkhx.player.plugin.api.PluginStorage
import platform.Foundation.NSUserDefaults

actual fun createDefaultPluginStorage(): PluginStorage = NSUserDefaultsPluginStorage()

actual fun createDefaultWebviewSniffer(): PlatformWebviewSniffer? = IosQuickJsRegistry.webviewSniffer

actual fun showPlatformToast(message: String, isLong: Boolean) {
    println("[PluginToast] $message")
}

class NSUserDefaultsPluginStorage : PluginStorage {
    private val defaults: NSUserDefaults
        get() = NSUserDefaults.standardUserDefaults

    private val prefix = "jkhx_plugin_storage:"

    override fun get(pluginId: String, key: String): String? =
        defaults.stringForKey("$prefix$pluginId:$key")

    override fun set(pluginId: String, key: String, value: String) {
        defaults.setObject(value, forKey = "$prefix$pluginId:$key")
    }

    override fun remove(pluginId: String, key: String) {
        defaults.removeObjectForKey("$prefix$pluginId:$key")
    }

    override fun clear(pluginId: String) {
        val targetPrefix = "$prefix$pluginId:"
        val allKeys = defaults.dictionaryRepresentation().keys
        for (k in allKeys) {
            val keyStr = k as? String ?: continue
            if (keyStr.startsWith(targetPrefix)) {
                defaults.removeObjectForKey(keyStr)
            }
        }
    }
}
