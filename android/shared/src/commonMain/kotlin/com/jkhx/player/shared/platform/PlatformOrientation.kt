package com.jkhx.player.shared.platform

enum class ScreenOrientationLock {
    UNLOCKED,
    PORTRAIT,
    LANDSCAPE
}

expect object PlatformOrientation {
    fun setLock(lock: ScreenOrientationLock)
}
