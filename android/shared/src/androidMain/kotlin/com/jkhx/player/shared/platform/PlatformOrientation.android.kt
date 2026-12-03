package com.jkhx.player.shared.platform

actual object PlatformOrientation {
    private var currentLock: ScreenOrientationLock = ScreenOrientationLock.UNLOCKED
    private var onChange: ((ScreenOrientationLock) -> Unit)? = null

    fun registerHandler(handler: (ScreenOrientationLock) -> Unit) {
        onChange = handler
    }

    actual fun setLock(lock: ScreenOrientationLock) {
        currentLock = lock
        onChange?.invoke(lock)
    }
}
