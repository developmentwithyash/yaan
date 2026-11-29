package com.yaan.feature.capture

enum class CaptureScript {
    DEVANAGARI,
    HAN_KANJI,
    LATIN,
    UNKNOWN,
}

data class CaptureLanguageResult(
    val isoCode: String,
    val script: CaptureScript,
)

/**
 * Lightweight Unicode-range detector classifying Latin, Devanagari, and Han/Kanji scripts (#144).
 */
object CaptureLanguageDetector {

    private val SPANISH_HINT_WORDS = setOf(
        "hola",
        "mañana",
        "manana",
        "para",
        "revisar",
        "gracias",
        "por",
        "reunion",
        "reunión",
        "documentación",
    )

    fun detect(text: String): CaptureLanguageResult {
        var devanagariCount = 0
        var cjkCount = 0
        var latinCount = 0

        for (ch in text) {
            val code = ch.code
            when {
                code in 0x0900..0x097F -> devanagariCount++
                code in 0x4E00..0x9FFF || code in 0x3040..0x309F || code in 0x30A0..0x30FF -> cjkCount++
                ch in 'A'..'Z' || ch in 'a'..'z' || code in 0x00C0..0x024F -> latinCount++
            }
        }

        return when {
            devanagariCount > 0 && devanagariCount >= cjkCount && devanagariCount >= latinCount ->
                CaptureLanguageResult(isoCode = "hi", script = CaptureScript.DEVANAGARI)
            cjkCount > 0 && cjkCount >= latinCount ->
                CaptureLanguageResult(isoCode = "ja", script = CaptureScript.HAN_KANJI)
            latinCount > 0 ->
                CaptureLanguageResult(isoCode = detectLatinLocale(text), script = CaptureScript.LATIN)
            else ->
                CaptureLanguageResult(isoCode = "und", script = CaptureScript.UNKNOWN)
        }
    }

    private fun detectLatinLocale(text: String): String {
        if ('ñ' in text || 'Ñ' in text || '¿' in text || '¡' in text) return "es"
        val words = text.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.isNotEmpty() }
        val spanishHits = words.count { it in SPANISH_HINT_WORDS }
        return if (spanishHits >= 2) "es" else "en"
    }
}
