package com.yaan.app.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModalEscapeHandlerTest {

    @Test
    fun escapeKeyDownDismissesOpenModal() {
        var dismissCount = 0

        val consumed = ModalEscapeHandler.handleKey(
            key = Key.Escape,
            eventType = KeyEventType.KeyDown,
            isModalOpen = true,
            onDismissRequest = { dismissCount++ }
        )

        assertTrue(consumed)
        assertEquals(1, dismissCount)
    }

    @Test
    fun escapeKeyUpDoesNotDismissModal() {
        var dismissCount = 0

        val consumed = ModalEscapeHandler.handleKey(
            key = Key.Escape,
            eventType = KeyEventType.KeyUp,
            isModalOpen = true,
            onDismissRequest = { dismissCount++ }
        )

        assertFalse(consumed)
        assertEquals(0, dismissCount)
    }

    @Test
    fun escapeKeyDoesNothingWhenNoModalIsOpen() {
        var dismissCount = 0

        val consumed = ModalEscapeHandler.handleKey(
            key = Key.Escape,
            eventType = KeyEventType.KeyDown,
            isModalOpen = false,
            onDismissRequest = { dismissCount++ }
        )

        assertFalse(consumed)
        assertEquals(0, dismissCount)
    }

    @Test
    fun nonEscapeKeysDoNotDismissOpenModal() {
        var dismissCount = 0

        val keys = listOf(Key.Enter, Key.Spacebar, Key.A, Key.Tab, Key.Backspace)
        for (key in keys) {
            val consumed = ModalEscapeHandler.handleKey(
                key = key,
                eventType = KeyEventType.KeyDown,
                isModalOpen = true,
                onDismissRequest = { dismissCount++ }
            )
            assertFalse(consumed, "Expected $key not to be consumed by ModalEscapeHandler")
        }

        assertEquals(0, dismissCount)
    }
}
