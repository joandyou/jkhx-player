package com.jkhx.player.shared.sync

expect object PlatformGoogleAuth {
    suspend fun signIn(clientId: String): Result<GoogleAuthResult>
}
