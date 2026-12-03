package com.jkhx.player.shared.sync

actual object PlatformGoogleAuth {
    actual suspend fun signIn(clientId: String): Result<GoogleAuthResult> {
        return Result.failure(UnsupportedOperationException("Android uses native Google Sign-In in :app"))
    }
}
