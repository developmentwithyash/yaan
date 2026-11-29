package com.yaan.feature.capture

import kotlin.test.Test
import kotlin.test.assertEquals

class CaptureLanguageDetectorTest {

    @Test
    fun `detects Latin English Spanish Devanagari Hindi and Han Kanji Japanese scripts`() {
        val hindi = CaptureLanguageDetector.detect("कल सुबह 7 बजे मीटिंग याद दिलाना")
        assertEquals("hi", hindi.isoCode)
        assertEquals(CaptureScript.DEVANAGARI, hindi.script)

        val japanese = CaptureLanguageDetector.detect("明日の会議メモを確認する")
        assertEquals("ja", japanese.isoCode)
        assertEquals(CaptureScript.HAN_KANJI, japanese.script)

        val spanish = CaptureLanguageDetector.detect("Mañana revisar documentación para el lanzamiento")
        assertEquals("es", spanish.isoCode)
        assertEquals(CaptureScript.LATIN, spanish.script)

        val english = CaptureLanguageDetector.detect("Draft architecture notes for encrypted sync")
        assertEquals("en", english.isoCode)
        assertEquals(CaptureScript.LATIN, english.script)
    }
}
