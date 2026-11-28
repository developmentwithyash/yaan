package com.yaan.app.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class)
class ModalEscapeKeyEventJvmTest {

    @Test
    fun jvmEscapeKeyPressedInvokesOnDismissRequest() {
        var dismissed = false
        val event = KeyEvent(key = Key.Escape, type = KeyEventType.KeyDown)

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
        val event = KeyEvent(key = Key.Escape, type = KeyEventType.KeyUp)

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
        val event = KeyEvent(key = Key.Enter, type = KeyEventType.KeyDown)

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
        val event = KeyEvent(key = Key.Escape, type = KeyEventType.KeyDown)

        val handled = DesktopKeyboardShortcutHandler.handleKeyEvent(event) { action ->
            capturedAction = action
        }

        assertTrue(handled)
        assertEquals(KeyboardShortcutAction.DISMISS_MODAL, capturedAction)
    }
}
