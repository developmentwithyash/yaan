package com.yaan.app.desktop

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModalFocusTrapTest {

    private class FakeFocusManager(var allowMove: Boolean = true) : FocusManager {
        val directions = mutableListOf<FocusDirection>()
        var clearFocusCalled = false
        override fun clearFocus(force: Boolean) {
            clearFocusCalled = true
        }
        override fun moveFocus(focusDirection: FocusDirection): Boolean {
            directions.add(focusDirection)
            return allowMove
        }
    }

    @Test
    fun `ModalFocusTrapCoordinator wraps Tab and Shift-Tab cyclically within modal boundaries`() {
        val coordinator = ModalFocusTrapCoordinator(listOf("title_input", "save_btn", "cancel_btn"))
        assertEquals("title_input", coordinator.currentTargetId)

        // Forward Tab wraps past cancel_btn back to title_input (never escaping modal)
        assertTrue(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyDown, isShiftPressed = false, isModalOpen = true))
        assertEquals("save_btn", coordinator.currentTargetId)

        assertTrue(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyDown, isShiftPressed = false, isModalOpen = true))
        assertEquals("cancel_btn", coordinator.currentTargetId)

        assertTrue(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyDown, isShiftPressed = false, isModalOpen = true))
        assertEquals("title_input", coordinator.currentTargetId)

        // Backward Shift+Tab from index 0 wraps back to last modal element
        assertTrue(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyDown, isShiftPressed = true, isModalOpen = true))
        assertEquals("cancel_btn", coordinator.currentTargetId)

        // When modal is closed or KeyUp or non-Tab key -> does not consume event
        assertFalse(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyDown, isShiftPressed = false, isModalOpen = false))
        assertFalse(coordinator.handleTabKey(Key.Tab, KeyEventType.KeyUp, isShiftPressed = false, isModalOpen = true))
        assertFalse(coordinator.handleTabKey(Key.Enter, KeyEventType.KeyDown, isShiftPressed = false, isModalOpen = true))
    }

    @Test
    fun `ModalFocusTrap traps focus via FocusManager even when moveFocus hits outer edge`() {
        val fakeFocusManager = FakeFocusManager(allowMove = false)
        val coordinator = ModalFocusTrapCoordinator(listOf("first", "last"))

        val consumedForward = ModalFocusTrap.processTabKey(
            key = Key.Tab,
            eventType = KeyEventType.KeyDown,
            isShiftPressed = false,
            isModalOpen = true,
            focusManager = fakeFocusManager,
            coordinator = coordinator
        )
        assertTrue(consumedForward)
        assertEquals(listOf(FocusDirection.Next), fakeFocusManager.directions)
        assertEquals("last", coordinator.currentTargetId)

        val consumedBackward = ModalFocusTrap.processTabKey(
            key = Key.Tab,
            eventType = KeyEventType.KeyDown,
            isShiftPressed = true,
            isModalOpen = true,
            focusManager = fakeFocusManager,
            coordinator = coordinator
        )
        assertTrue(consumedBackward)
        assertEquals(FocusDirection.Previous, fakeFocusManager.directions.last())
        assertEquals("first", coordinator.currentTargetId)
    }
}
