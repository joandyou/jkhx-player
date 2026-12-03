package com.jkhx.player.plugin.runtime

fun interface NativeBridgeCallback {
    fun onNativeCall(action: String, payloadJson: String): String
}

expect class QuickJsBridge() {
    fun nativeCreateRuntime(memLimit: Long, stackSize: Long): Long
    fun nativeDestroyRuntime(rtPtr: Long)
    fun nativeCreateContext(rtPtr: Long): Long
    fun nativeDestroyContext(ctxPtr: Long)
    fun nativeSetTimeout(rtPtr: Long, timeoutMs: Long)
    fun nativeEval(ctxPtr: Long, script: String, filename: String): String?
    fun nativeRegisterBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback)
}
