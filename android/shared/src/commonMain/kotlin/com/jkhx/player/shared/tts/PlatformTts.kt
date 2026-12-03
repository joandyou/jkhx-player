package com.jkhx.player.shared.tts

expect object PlatformTts {
    fun speak(text: String, language: String = "vi-VN", rate: Double = 1.0)
    fun playAudioBytes(bytes: ByteArray)
    fun stop()
    fun setSpeakingCallback(onChanged: ((Boolean) -> Unit)?)
}
