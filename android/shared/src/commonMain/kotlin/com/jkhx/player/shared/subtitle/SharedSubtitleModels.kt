package com.jkhx.player.shared.subtitle

data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class RemoteSubtitleItem(
    val id: String,
    val providerName: String,
    val title: String,
    val language: String,
    val url: String,
    val downloadFileId: Int? = null
)

object SharedSrtParser {
    private val TAG_REGEX = Regex("<[^>]*>")
    private val ASS_TAG_REGEX = Regex("\\{\\\\[^}]*\\}")
    private val TIMECODE_LINE_REGEX = Regex("""(\d{1,2}:\d{2}(?::\d{2})?[.,]\d{1,3})\s*-->\s*(\d{1,2}:\d{2}(?::\d{2})?[.,]\d{1,3})""")
    private val HTML_ENTITIES = mapOf(
        "&nbsp;" to " ",
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&quot;" to "\"",
        "&#39;" to "'",
        "&apos;" to "'"
    )

    fun cleanText(text: String): String {
        var clean = text.replace("\uFEFF", "").replace(TAG_REGEX, "").replace(ASS_TAG_REGEX, "")
        for ((k, v) in HTML_ENTITIES) {
            clean = clean.replace(k, v)
        }
        return clean.trim()
    }

    fun timecodeToMs(timecode: String): Long {
        val clean = timecode.trim().replace(',', '.')
        val parts = clean.split(':')
        return try {
            when (parts.size) {
                3 -> {
                    val hours = parts[0].toLong()
                    val minutes = parts[1].toLong()
                    val secParts = parts[2].split('.')
                    val secs = secParts[0].toLong()
                    val ms = if (secParts.size > 1) secParts[1].padEnd(3, '0').take(3).toLong() else 0L
                    (hours * 3600 + minutes * 60 + secs) * 1000L + ms
                }
                2 -> {
                    val minutes = parts[0].toLong()
                    val secParts = parts[1].split('.')
                    val secs = secParts[0].toLong()
                    val ms = if (secParts.size > 1) secParts[1].padEnd(3, '0').take(3).toLong() else 0L
                    (minutes * 60 + secs) * 1000L + ms
                }
                else -> 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    fun msToSrtTimecode(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        fun p2(v: Long) = if (v < 10) "0$v" else "$v"
        fun p3(v: Long) = v.toString().padStart(3, '0')
        return "${p2(hours)}:${p2(minutes)}:${p2(secs)},${p3(millis)}"
    }

    fun parse(raw: String): List<SubtitleCue> {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.split('\n')
        val cues = mutableListOf<SubtitleCue>()
        var i = 0
        var cueCounter = 1

        while (i < lines.size) {
            val line = lines[i].trim()
            val match = TIMECODE_LINE_REGEX.find(line)
            if (match != null) {
                val startMs = timecodeToMs(match.groupValues[1])
                val endMs = timecodeToMs(match.groupValues[2])
                i++
                val textLines = mutableListOf<String>()
                while (i < lines.size && lines[i].isNotBlank()) {
                    val cleaned = cleanText(lines[i])
                    if (cleaned.isNotEmpty()) textLines.add(cleaned)
                    i++
                }
                val joined = textLines.joinToString("\n").trim()
                if (joined.isNotEmpty() && endMs > startMs) {
                    cues.add(SubtitleCue(index = cueCounter++, startMs = startMs, endMs = endMs, text = joined))
                }
            } else {
                i++
            }
        }
        return cues
    }

    fun formatSrt(cues: List<SubtitleCue>): String {
        val sb = StringBuilder()
        cues.forEachIndexed { idx, cue ->
            sb.append(idx + 1).append('\n')
            sb.append(msToSrtTimecode(cue.startMs)).append(" --> ").append(msToSrtTimecode(cue.endMs)).append('\n')
            sb.append(cue.text).append("\n\n")
        }
        return sb.toString()
    }
}
