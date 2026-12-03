package com.jkhx.player.shared.tts

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class SharedTtsVoice(
    val id: String,
    val name: String,
    val edgeVoice: String
)

val SharedTtsVoices: List<SharedTtsVoice> = listOf(
    SharedTtsVoice("bao_nam", "Bảo Nam", "vi-VN-NamMinhNeural"),
    SharedTtsVoice("minh_quang", "Minh Quang", "vi-VN-NamMinhNeural"),
    SharedTtsVoice("tuan_khang", "Tuấn Khang", "vi-VN-NamMinhNeural"),
    SharedTtsVoice("phuong_vy", "Phương Vy", "vi-VN-HoaiMyNeural"),
    SharedTtsVoice("mai_chi", "Mai Chi", "vi-VN-HoaiMyNeural"),
    SharedTtsVoice("anh_duong", "Ánh Dương", "vi-VN-HoaiMyNeural")
)

class SharedTtsGatewayClient(
    private val httpClient: HttpClient
) {
    suspend fun synthesize(
        endpoint: String,
        apiKey: String,
        text: String,
        voiceId: String,
        speechRate: Double
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cleanEndpoint = endpoint.trim()
        val cleanText = text.replace(Regex("<[^>]*>"), "").trim()
        if (cleanEndpoint.isBlank() || cleanText.isBlank()) return@withContext null

        val fullUrl = when {
            cleanEndpoint.endsWith("/v1/audio/speech", ignoreCase = true) -> cleanEndpoint
            cleanEndpoint.endsWith("/v1", ignoreCase = true) -> "$cleanEndpoint/audio/speech"
            else -> cleanEndpoint.trimEnd('/') + "/v1/audio/speech"
        }

        val voice = SharedTtsVoices.firstOrNull { it.id == voiceId } ?: SharedTtsVoices.first()
        val cleanKey = apiKey.trim()
        val speed = speechRate.coerceIn(0.5, 2.0)

        for (modelCandidate in listOf("tts-1", "tts-1-hd", "gpt-4o-mini-tts")) {
            val payload = buildJsonObject {
                put("model", modelCandidate)
                put("input", cleanText)
                put("voice", voice.edgeVoice)
                put("speed", speed)
                put("response_format", "mp3")
            }.toString()

            val bytes = runCatching {
                withTimeout(15_000L) {
                    val resp = httpClient.post(fullUrl) {
                        contentType(ContentType.Application.Json)
                        if (cleanKey.isNotBlank()) {
                            header("Authorization", "Bearer $cleanKey")
                        }
                        setBody(payload)
                    }
                    if (resp.status.isSuccess()) {
                        resp.body<ByteArray>().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                }
            }.getOrNull()

            if (bytes != null) return@withContext bytes
        }
        null
    }
}
