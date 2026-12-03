package com.jkhx.player.shared

import com.jkhx.player.plugin.runtime.IosQuickJsDriver
import com.jkhx.player.plugin.runtime.IosQuickJsRegistry
import com.jkhx.player.plugin.runtime.NativeBridgeCallback
import com.jkhx.player.plugin.runtime.PlatformWebviewSniffer

interface IosQuickJsSwiftDriver {
    fun createRuntime(memLimit: Long, stackSize: Long): Long
    fun destroyRuntime(rtPtr: Long)
    fun createContext(rtPtr: Long): Long
    fun destroyContext(ctxPtr: Long)
    fun setTimeout(rtPtr: Long, timeoutMs: Long)
    fun eval(ctxPtr: Long, script: String, filename: String): String?
    fun registerBridge(ctxPtr: Long, onNativeCall: (String, String) -> String)
}

interface IosSnifferSwiftDriver {
    suspend fun sniff(
        url: String,
        injectJs: String,
        timeoutMs: Long,
        headers: Map<String, String>
    ): String?
}

fun registerIosPluginDrivers(
    quickJsDriver: IosQuickJsSwiftDriver,
    snifferDriver: IosSnifferSwiftDriver
) {
    IosQuickJsRegistry.driver = object : IosQuickJsDriver {
        override fun createRuntime(memLimit: Long, stackSize: Long): Long =
            quickJsDriver.createRuntime(memLimit, stackSize)

        override fun destroyRuntime(rtPtr: Long) =
            quickJsDriver.destroyRuntime(rtPtr)

        override fun createContext(rtPtr: Long): Long =
            quickJsDriver.createContext(rtPtr)

        override fun destroyContext(ctxPtr: Long) =
            quickJsDriver.destroyContext(ctxPtr)

        override fun setTimeout(rtPtr: Long, timeoutMs: Long) =
            quickJsDriver.setTimeout(rtPtr, timeoutMs)

        override fun eval(ctxPtr: Long, script: String, filename: String): String? =
            quickJsDriver.eval(ctxPtr, script, filename)

        override fun registerBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback) =
            quickJsDriver.registerBridge(ctxPtr) { action, payload ->
                bridgeHandler.onNativeCall(action, payload)
            }
    }

    IosQuickJsRegistry.webviewSniffer = object : PlatformWebviewSniffer {
        override suspend fun sniff(
            url: String,
            injectJs: String,
            timeoutMs: Long,
            headers: Map<String, String>
        ): String? = snifferDriver.sniff(url, injectJs, timeoutMs, headers)
    }
}

fun registerIosOrientationHandler(callback: (String) -> Unit) {
    com.jkhx.player.shared.platform.PlatformOrientation.registerIosHandler(callback)
}
