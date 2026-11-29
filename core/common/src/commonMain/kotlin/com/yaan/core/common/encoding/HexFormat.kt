package com.yaan.core.common.encoding

/**
 * Pure-Kotlin hardened hexadecimal encoding/decoding helpers (Issue #134).
 */
object HexFormat {

    private const val HEX_CHARS = "0123456789abcdef"

    fun ByteArray.toHex(): String {
        if (isEmpty()) return ""
        val out = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            out.append(HEX_CHARS[v ushr 4])
            out.append(HEX_CHARS[v and 0x0F])
        }
        return out.toString()
    }

    fun String.fromHexOrNull(): ByteArray? {
        if (length % 2 != 0) return null
        if (isEmpty()) return byteArrayOf()
        val out = ByteArray(length / 2)
        var i = 0
        while (i < length) {
            val hi = hexNibble(this[i]) ?: return null
            val lo = hexNibble(this[i + 1]) ?: return null
            out[i / 2] = ((hi shl 4) or lo).toByte()
            i += 2
        }
        return out
    }

    private fun hexNibble(c: Char): Int? = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> null
    }
}
