package com.yaan.app.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.toComposeEvent
import java.awt.Canvas
import java.awt.event.KeyEvent as AwtKeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class)
class ModalEscapeKeyEventJvmTest {

    private val dummyComponent = Canvas()

    private fun awtKeyEvent(id: Int, keyCode: Int, keyChar: Char): KeyEvent {
        return AwtKeyEvent(
            dummyComponent,
            id,
            System.currentTimeMillis(),
            0,
            keyCode,
            keyChar
        ).toComposeEvent()
    }

    @Test
    fun jvmEscapeKeyPressedInvokesOnDismissRequest() {
        var dismissed = false
        val event = awtKeyEvent(AwtKeyEvent.KEY_PRESSED, AwtKeyEvent.VK_ESCAPE, '\u001B')

        val handled = ModalEscapeHandler.handleKeyEvent(
            event = event,
            isModalOpen = true,
            onDismissRequest = { dismissed = true }
        )

        assertTrue(handled)
        assertTrue(dismissed)
    }

    @Test
    fun jvmEscapeKeyReleasedIsIgnored() {
        var dismissed = false
        val event = awtKeyEvent(AwtKeyEvent.KEY_RELEASED, AwtKeyEvent.VK_ESCAPE, '\u001B')

        val handled = ModalEscapeHandler.handleKeyEvent(
            event = event,
            isModalOpen = true,
            onDismissRequest = { dismissed = true }
        )

        assertFalse(handled)
        assertFalse(dismissed)
    }

    @Test
    fun jvmEnterKeyDoesNotTriggerModalDismissal() {
        var dismissed = false
        val event = awtKeyEvent(AwtKeyEvent.KEY_PRESSED, AwtKeyEvent.VK_ENTER, '\n')

        val handled = ModalEscapeHandler.handleKeyEvent(
            event = event,
            isModalOpen = true,
            onDismissRequest = { dismissed = true }
        )

        assertFalse(handled)
        assertFalse(dismissed)
    }

    @Test
    fun desktopShortcutHandlerRoutesJvmEscapeKeyEventToDismissModal() {
        var capturedAction: KeyboardShortcutAction? = null
        val event = awtKeyEvent(AwtKeyEvent.KEY_PRESSED, AwtKeyEvent.VK_ESCAPE, '\u001B')

        val handled = DesktopKeyboardShortcutHandler.handleKeyEvent(event) { action ->
            capturedAction = action
        }

        assertTrue(handled)
        assertEquals(KeyboardShortcutAction.DISMISS_MODAL, capturedAction)
    }
}
