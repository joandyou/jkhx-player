package com.jkhx.player.shared.platform

import kotlin.concurrent.Volatile

actual object PlatformOrientation {
    @Volatile
    private var handler: ((String) -> Unit)? = null

    fun registerIosHandler(callback: (String) -> Unit) {
        handler = callback
    }

    actual fun setLock(lock: ScreenOrientationLock) {
        handler?.invoke(lock.name)
    }
}

fun registerIosOrientationHandler(callback: (String) -> Unit) {
    PlatformOrientation.registerIosHandler(callback)
}
