package com.jkhx.player.core.network

/**
 * Pure Kotlin UTF-8 URL component encoder (RFC 3986 unreserved + space as '+').
 */
fun encodeUrlComponent(value: String): String {
    val bytes = value.encodeToByteArray()
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        val isUnreserved = (c in 'A'.code..'Z'.code) ||
            (c in 'a'.code..'z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '*'.code
        when {
            c == ' '.code -> sb.append('+')
            isUnreserved -> sb.append(c.toChar())
            else -> {
                sb.append('%')
                val hi = (c ushr 4) and 0xF
                val lo = c and 0xF
                sb.append(HEX_CHARS[hi])
                sb.append(HEX_CHARS[lo])
            }
        }
    }
    return sb.toString()
}

private const val HEX_CHARS = "0123456789ABCDEF"
