package com.yaan.core.common.encoding

import com.yaan.core.common.encoding.HexFormat.fromHexOrNull
import com.yaan.core.common.encoding.HexFormat.toHex
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HexFormatTest {

    @Test
    fun testRoundTripLowercaseAndUppercaseHex() {
        val raw = byteArrayOf(0x00, 0x0F, 0x7A, 0xFF.toByte(), 0x80.toByte())
        val encoded = raw.toHex()
        assertEquals("000f7aff80", encoded)
        assertContentEquals(raw, encoded.fromHexOrNull())
        assertContentEquals(raw, "000F7AFF80".fromHexOrNull())
    }

    @Test
    fun testEmptyOddLengthAndInvalidCharacters() {
        assertEquals("", byteArrayOf().toHex())
        assertContentEquals(byteArrayOf(), "".fromHexOrNull())
        assertNull("abc".fromHexOrNull())
        assertNull("zzzz".fromHexOrNull())
        assertNull("0g".fromHexOrNull())
        assertNull("-1".fromHexOrNull())
    }
}
