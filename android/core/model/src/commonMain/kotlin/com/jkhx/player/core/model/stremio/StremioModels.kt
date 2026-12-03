package com.jkhx.player.core.model.stremio

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

/**
 * Bộ giải mã linh hoạt cho StremioResourceDefinition:
 * Hỗ trợ cả dạng String ("catalog") lẫn Object ({"name": "catalog", "types": [...]})
 */
object StremioResourceSerializer : KSerializer<StremioResourceDefinition> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun deserialize(decoder: Decoder): StremioResourceDefinition {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw IllegalStateException("This serializer can only be used with Json")
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> StremioResourceDefinition(name = element.content)
            is JsonObject -> {
                val name = element["name"]?.jsonPrimitive?.content ?: ""
                val types = element["types"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                val idPrefixes = element["idPrefixes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                StremioResourceDefinition(name = name, types = types, idPrefixes = idPrefixes)
            }
            else -> StremioResourceDefinition(name = "")
        }
    }

    override fun serialize(encoder: Encoder, value: StremioResourceDefinition) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw IllegalStateException("This serializer can only be used with Json")
        if (value.types.isEmpty() && value.idPrefixes.isEmpty()) {
            jsonEncoder.encodeJsonElement(JsonPrimitive(value.name))
        } else {
            val jsonObject = buildJsonObject {
                put("name", value.name)
                if (value.types.isNotEmpty()) {
                    put("types", buildJsonArray {
                        value.types.forEach { add(JsonPrimitive(it)) }
                    })
                }
                if (value.idPrefixes.isNotEmpty()) {
                    put("idPrefixes", buildJsonArray {
                        value.idPrefixes.forEach { add(JsonPrimitive(it)) }
                    })
                }
            }
            jsonEncoder.encodeJsonElement(jsonObject)
        }
    }
}

/**
 * Bộ giải mã linh hoạt cho StremioExtraItem:
 * Hỗ trợ cả dạng String ("genre") lẫn Object ({"name": "genre", "isRequired": false, "options": [...]})
 */
object StremioExtraSerializer : KSerializer<StremioExtraItem> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun deserialize(decoder: Decoder): StremioExtraItem {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw IllegalStateException("This serializer can only be used with Json")
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> StremioExtraItem(name = element.content)
            is JsonObject -> {
                val name = element["name"]?.jsonPrimitive?.content ?: ""
                val isRequired = element["isRequired"]?.jsonPrimitive?.booleanOrNull ?: false
                val options = element["options"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                StremioExtraItem(name = name, isRequired = isRequired, options = options)
            }
            else -> StremioExtraItem(name = "")
        }
    }

    override fun serialize(encoder: Encoder, value: StremioExtraItem) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw IllegalStateException("This serializer can only be used with Json")
        if (value.options.isEmpty() && !value.isRequired) {
            jsonEncoder.encodeJsonElement(JsonPrimitive(value.name))
        } else {
            val jsonObject = buildJsonObject {
                put("name", value.name)
                if (value.isRequired) {
                    put("isRequired", true)
                }
                if (value.options.isNotEmpty()) {
                    put("options", buildJsonArray {
                        value.options.forEach { add(JsonPrimitive(it)) }
                    })
                }
            }
            jsonEncoder.encodeJsonElement(jsonObject)
        }
    }
}

@Serializable(with = StremioResourceSerializer::class)
data class StremioResourceDefinition(
    val name: String,
    val types: List<String> = emptyList(),
    val idPrefixes: List<String> = emptyList()
)

@Serializable(with = StremioExtraSerializer::class)
data class StremioExtraItem(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String> = emptyList()
)

@Serializable
data class StremioCatalogDefinition(
    val type: String,
    val id: String,
    val name: String? = null,
    val genres: List<String> = emptyList(),
    val extra: List<StremioExtraItem> = emptyList()
) {
    val displayName: String get() = name ?: "$type - $id"
}

@Serializable
data class StremioBehaviorHints(
    val configurable: Boolean = false,
    val configurationRequired: Boolean = false,
    val configurationUrl: String? = null
)

@Serializable
data class StremioManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String? = null,
    val resources: List<StremioResourceDefinition> = emptyList(),
    val types: List<String> = emptyList(),
    val catalogs: List<StremioCatalogDefinition> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
    val logo: String? = null,
    val icon: String? = null,
    val background: String? = null,
    val behaviorHints: StremioBehaviorHints? = null
) {
    fun hasResource(resName: String): Boolean =
        resources.any { it.name.equals(resName, ignoreCase = true) }

    val effectiveIconUrl: String?
        get() = icon ?: logo

    fun getConfigureUrl(addonUrl: String): String? {
        if (!behaviorHints?.configurationUrl.isNullOrBlank()) {
            return behaviorHints?.configurationUrl
        }
        val isConfigurable = behaviorHints?.configurable == true || behaviorHints?.configurationRequired == true
        if (isConfigurable) {
            return if (addonUrl.contains("/manifest.json")) {
                addonUrl.replace("/manifest.json", "/configure")
            } else {
                addonUrl.trimEnd('/') + "/configure"
            }
        }
        return null
    }
}

@Serializable
data class StremioMetaPreview(
    val id: String,
    val type: String,
    val name: String? = null,
    val title: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val year: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList()
) {
    val displayName: String get() = name ?: title ?: id
    val displayPoster: String? get() = poster ?: logo
    val displayYear: Int? get() = year?.toIntOrNull() ?: releaseInfo?.take(4)?.toIntOrNull()
}

@Serializable
data class StremioCatalogResponse(
    val metas: List<StremioMetaPreview> = emptyList()
)

@Serializable
data class StremioVideo(
    val id: String,
    val title: String? = null,
    val name: String? = null,
    val released: String? = null,
    val thumbnail: String? = null,
    val episode: Int? = null,
    val season: Int? = null,
    val overview: String? = null
) {
    val displayTitle: String get() = title ?: name ?: "Tập ${episode ?: 1}"
}

@Serializable
data class StremioTrailer(
    val source: String? = null,
    val type: String? = null
)

@Serializable
data class StremioMetaDetail(
    val id: String,
    val type: String,
    val name: String? = null,
    val title: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val year: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val director: List<String> = emptyList(),
    val runtime: String? = null,
    val trailers: List<StremioTrailer> = emptyList(),
    val videos: List<StremioVideo> = emptyList()
) {
    val displayName: String get() = name ?: title ?: id
    val displayPoster: String? get() = poster ?: logo
    val displayYear: Int? get() = year?.toIntOrNull() ?: releaseInfo?.take(4)?.toIntOrNull()
}

@Serializable
data class StremioMetaResponse(
    val meta: StremioMetaDetail? = null
)

@Serializable
data class StremioProxyHeaders(
    val request: Map<String, String> = emptyMap(),
    val response: Map<String, String> = emptyMap()
)

@Serializable
data class StremioStreamBehaviorHints(
    val notWebReady: Boolean = false,
    val bingeGroup: String? = null,
    val proxyHeaders: StremioProxyHeaders? = null,
    val headers: Map<String, String> = emptyMap()
) {
    val allRequestHeaders: Map<String, String>
        get() {
            val map = mutableMapOf<String, String>()
            proxyHeaders?.request?.let { map.putAll(it) }
            map.putAll(headers)
            return map
        }
}

@Serializable
data class StremioStreamSubtitle(
    val id: String? = null,
    val url: String,
    val lang: String = "vi",
    val title: String? = null,
    val label: String? = null,
    @SerialName("SubFileName") val subFileName: String? = null
) {
    val displayTitle: String?
        get() = title ?: label ?: subFileName ?: id
}

@Serializable
data class StremioSubtitleResponse(
    val subtitles: List<StremioStreamSubtitle> = emptyList()
)

@Serializable
data class StremioStream(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val quality: String? = null,
    val url: String? = null,
    val externalUrl: String? = null,
    val type: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val sources: List<String> = emptyList(),
    val behaviorHints: StremioStreamBehaviorHints? = null,
    val subtitles: List<StremioStreamSubtitle> = emptyList()
) {
    val displayTitle: String
        get() = listOfNotNull(name, title ?: description)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .ifBlank { "Stream" }

    val effectiveUrl: String?
        get() = url ?: externalUrl

    val isTorrent: Boolean
        get() = !infoHash.isNullOrBlank()
}

@Serializable
data class StremioStreamResponse(
    val streams: List<StremioStream> = emptyList()
)

@Serializable
data class StremioTorrentFile(
    val name: String = "",
    val length: Long = 0L,
    val path: String? = null,
    val progress: Double = 0.0,
    val downloaded: Long = 0L
)

@Serializable
data class StremioTorrentStats(
    val infoHash: String? = null,
    val name: String? = null,
    val peers: Int = 0,
    val downloadSpeed: Double = 0.0,
    val uploadSpeed: Double = 0.0,
    val downloaded: Long = 0L,
    val uploaded: Long = 0L,
    val streamProgress: Double = 0.0,
    val streamLen: Long = 0L,
    val streamName: String? = null,
    val isFinished: Boolean = false,
    val swarmConnections: Int = 0,
    val swarmSize: Int = 0,
    val files: List<StremioTorrentFile> = emptyList()
) {
    val downloadSpeedFormatted: String
        get() {
            val speed = downloadSpeed.toLong()
            return when {
                speed >= 1024L * 1024L -> "${formatDecimal(speed.toDouble() / (1024.0 * 1024.0), 1)} MB/s"
                speed >= 1024L -> "${formatDecimal(speed.toDouble() / 1024.0, 0)} KB/s"
                speed > 0 -> "$speed B/s"
                else -> "0 KB/s"
            }
        }

    val downloadedFormatted: String
        get() {
            val bytes = downloaded.toDouble()
            val mebibyte = 1024.0 * 1024.0
            val gibibyte = 1024.0 * 1024.0 * 1024.0
            return when {
                bytes >= gibibyte -> "${formatDecimal(bytes / gibibyte, 2)} GB"
                bytes >= mebibyte -> "${formatDecimal(bytes / mebibyte, 1)} MB"
                bytes >= 1024.0 -> "${formatDecimal(bytes / 1024.0, 0)} KB"
                else -> "${downloaded} B"
            }
        }

    val streamLenFormatted: String
        get() = when {
            streamLen >= 1024L * 1024L * 1024L -> "${formatDecimal(streamLen.toDouble() / (1024.0 * 1024.0 * 1024.0), 2)} GB"
            streamLen >= 1024L * 1024L -> "${formatDecimal(streamLen.toDouble() / (1024.0 * 1024.0), 1)} MB"
            else -> "$streamLen B"
        }
}

@Serializable
data class StremioServerSettingsValues(
    val serverVersion: String? = null,
    val cacheSize: Double? = null,
    val btMaxConnections: Int? = null,
    val btEnableDht: Boolean = true,
    val btProfile: String? = null
) {
    val cacheSizeFormatted: String
        get() {
            val bytes = cacheSize?.toLong() ?: 0L
            return when {
                bytes >= 1024L * 1024L * 1024L -> "${formatDecimal(bytes.toDouble() / (1024.0 * 1024.0 * 1024.0), 1)} GiB"
                bytes >= 1024L * 1024L -> "${formatDecimal(bytes.toDouble() / (1024.0 * 1024.0), 0)} MiB"
                else -> "0 B"
            }
        }
}

private fun formatDecimal(value: Double, decimals: Int): String {
    if (decimals <= 0) return value.roundToLong().toString()
    var factor = 1L
    repeat(decimals) { factor *= 10L }
    val scaled = (value * factor).roundToLong()
    val sign = if (scaled < 0L) "-" else ""
    val absVal = if (scaled < 0L) -scaled else scaled
    val intPart = absVal / factor
    val fracPart = (absVal % factor).toString().padStart(decimals, '0')
    return "$sign$intPart.$fracPart"
}

@Serializable
data class StremioServerSettings(
    val baseUrl: String? = null,
    val values: StremioServerSettingsValues? = null
)

data class StremioServerHealth(
    val isOnline: Boolean,
    val latencyMs: Long = 0L,
    val version: String? = null,
    val cacheSizeFormatted: String? = null,
    val rawCacheSize: Long? = null,
    val btProfile: String? = null,
    val maxConnections: Int? = null
)

