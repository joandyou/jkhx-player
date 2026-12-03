package com.jkhx.player.plugin.runtime

import com.jkhx.player.core.model.PluginExecutionError

interface IosQuickJsDriver {
    fun createRuntime(memLimit: Long, stackSize: Long): Long
    fun destroyRuntime(rtPtr: Long)
    fun createContext(rtPtr: Long): Long
    fun destroyContext(ctxPtr: Long)
    fun setTimeout(rtPtr: Long, timeoutMs: Long)
    fun eval(ctxPtr: Long, script: String, filename: String): String?
    fun registerBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback)
}

object IosQuickJsRegistry {
    var driver: IosQuickJsDriver? = null
    var webviewSniffer: PlatformWebviewSniffer? = null
}

actual class QuickJsBridge actual constructor() {
    private val driver: IosQuickJsDriver
        get() = requireNotNull(IosQuickJsRegistry.driver) {
            "IosQuickJsRegistry.driver must be registered on iOS app startup"
        }

    actual fun nativeCreateRuntime(memLimit: Long, stackSize: Long): Long =
        driver.createRuntime(memLimit, stackSize)

    actual fun nativeDestroyRuntime(rtPtr: Long) =
        driver.destroyRuntime(rtPtr)

    actual fun nativeCreateContext(rtPtr: Long): Long =
        driver.createContext(rtPtr)

    actual fun nativeDestroyContext(ctxPtr: Long) =
        driver.destroyContext(ctxPtr)

    actual fun nativeSetTimeout(rtPtr: Long, timeoutMs: Long) =
        driver.setTimeout(rtPtr, timeoutMs)

    actual fun nativeEval(ctxPtr: Long, script: String, filename: String): String? {
        val res = driver.eval(ctxPtr, script, filename) ?: return null
        if (res.startsWith("__JKHX_QJS_ERR__:")) {
            throw PluginExecutionError(
                pluginId = filename,
                method = "eval",
                message = res.removePrefix("__JKHX_QJS_ERR__:")
            )
        }
        return res
    }

    actual fun nativeRegisterBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback) =
        driver.registerBridge(ctxPtr, bridgeHandler)
}
