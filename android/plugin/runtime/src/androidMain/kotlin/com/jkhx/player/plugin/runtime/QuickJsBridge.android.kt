package com.jkhx.player.plugin.runtime

actual class QuickJsBridge actual constructor() {
    companion object {
        init {
            try {
                System.loadLibrary("quickjs-ng")
            } catch (_: UnsatisfiedLinkError) {
                // In pure unit test environment without native lib loaded
            }
        }
    }

    actual external fun nativeCreateRuntime(memLimit: Long, stackSize: Long): Long
    actual external fun nativeDestroyRuntime(rtPtr: Long)
    actual external fun nativeCreateContext(rtPtr: Long): Long
    actual external fun nativeDestroyContext(ctxPtr: Long)
    actual external fun nativeSetTimeout(rtPtr: Long, timeoutMs: Long)
    actual external fun nativeEval(ctxPtr: Long, script: String, filename: String): String?
    actual external fun nativeRegisterBridge(ctxPtr: Long, bridgeHandler: NativeBridgeCallback)
}
