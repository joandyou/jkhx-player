package com.jkhx.player.shared.sync

import com.jkhx.player.shared.IosGoogleAuthBridgeHolder
import com.jkhx.player.shared.IosGoogleAuthCallback
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

actual object PlatformGoogleAuth {
    actual suspend fun signIn(clientId: String): Result<GoogleAuthResult> {
        val driver = IosGoogleAuthBridgeHolder.driver
            ?: return Result.failure(IllegalStateException("iOS Google Auth driver not registered"))
        return suspendCancellableCoroutine { cont ->
            driver.signIn(
                clientId = clientId,
                callback = object : IosGoogleAuthCallback {
                    override fun onSuccess(email: String, accessToken: String, refreshToken: String) {
                        if (cont.isActive) {
                            cont.resume(Result.success(GoogleAuthResult(email, accessToken, refreshToken)))
                        }
                    }

                    override fun onError(message: String) {
                        if (cont.isActive) {
                            cont.resume(Result.failure(Exception(message)))
                        }
                    }
                }
            )
        }
    }
}
