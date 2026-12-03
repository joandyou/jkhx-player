package com.jkhx.player.plugin.runtime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.jkhx.player.core.network.HttpBridgeClient
import com.jkhx.player.plugin.api.PluginLogger
import com.jkhx.player.plugin.api.PluginStorage

private fun findApplicationContext(): Context? {
    return runCatching {
        val appClass = Class.forName("com.jkhx.player.JkhxApplication")
        val field = appClass.getDeclaredField("instance")
        field.isAccessible = true
        field.get(null) as? Context
    }.getOrNull()
}

actual fun createDefaultPluginStorage(): PluginStorage {
    val ctx = findApplicationContext()
    return if (ctx != null) SharedPreferencesPluginStorage(ctx) else DefaultPluginStorage()
}

actual fun createDefaultWebviewSniffer(): PlatformWebviewSniffer? {
    val ctx = findApplicationContext() ?: return null
    return HeadlessWebviewSniffer(ctx)
}

actual fun showPlatformToast(message: String, isLong: Boolean) {
    val ctx = findApplicationContext() ?: return
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(ctx, message, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}

fun QuickJsRuntime(
    context: Context?,
    httpBridgeClient: HttpBridgeClient = HttpBridgeClient(),
    storage: PluginStorage? = null,
    logger: PluginLogger = DefaultPluginLogger(),
    memoryLimitBytes: Long = 64 * 1024 * 1024L,
    stackSizeBytes: Long = 0L
): QuickJsRuntime {
    val resolvedStorage = storage ?: (if (context != null) SharedPreferencesPluginStorage(context) else DefaultPluginStorage())
    return QuickJsRuntime(
        httpBridgeClient = httpBridgeClient,
        storage = resolvedStorage,
        logger = logger,
        webviewSnifferProvider = {
            val ctx = context ?: findApplicationContext()
            if (ctx != null) HeadlessWebviewSniffer(ctx) else null
        },
        toastHandler = { msg, isLong ->
            val ctx = context ?: findApplicationContext()
            if (ctx != null) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(ctx, msg, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
                }
            }
        },
        memoryLimitBytes = memoryLimitBytes,
        stackSizeBytes = stackSizeBytes
    )
}

class SharedPreferencesPluginStorage(private val context: Context) : PluginStorage {
    private val prefs = context.getSharedPreferences("jkhx_plugin_storage", Context.MODE_PRIVATE)
    override fun get(pluginId: String, key: String): String? = prefs.getString("$pluginId:$key", null)
    override fun set(pluginId: String, key: String, value: String) {
        prefs.edit().putString("$pluginId:$key", value).apply()
    }
    override fun remove(pluginId: String, key: String) {
        prefs.edit().remove("$pluginId:$key").apply()
    }
    override fun clear(pluginId: String) {
        val prefix = "$pluginId:"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }
}
