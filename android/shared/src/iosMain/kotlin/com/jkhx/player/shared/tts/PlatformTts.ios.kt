package com.jkhx.player.shared.tts

import com.jkhx.player.shared.IosTtsBridgeHolder
import com.jkhx.player.shared.IosTtsSpeakingListener

actual object PlatformTts {
    actual fun speak(text: String, language: String, rate: Double) {
        IosTtsBridgeHolder.driver?.speak(text, language, rate)
    }

    actual fun playAudioBytes(bytes: ByteArray) {
        IosTtsBridgeHolder.driver?.playAudioBytes(bytes)
    }

    actual fun stop() {
        IosTtsBridgeHolder.driver?.stop()
    }

    actual fun setSpeakingCallback(onChanged: ((Boolean) -> Unit)?) {
        val driver = IosTtsBridgeHolder.driver ?: return
        if (onChanged == null) {
            driver.setSpeakingListener(null)
        } else {
            driver.setSpeakingListener(object : IosTtsSpeakingListener {
                override fun onSpeakingChanged(isSpeaking: Boolean) {
                    onChanged(isSpeaking)
                }
            })
        }
    }
}
