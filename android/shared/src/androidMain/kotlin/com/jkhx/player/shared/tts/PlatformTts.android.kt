package com.jkhx.player.shared.tts

actual object PlatformTts {
    actual fun speak(text: String, language: String, rate: Double) {}
    actual fun playAudioBytes(bytes: ByteArray) {}
    actual fun stop() {}
    actual fun setSpeakingCallback(onChanged: ((Boolean) -> Unit)?) {}
}
