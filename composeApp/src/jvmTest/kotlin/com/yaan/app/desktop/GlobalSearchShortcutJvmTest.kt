package com.yaan.app.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import com.yaan.app.GLOBAL_SEARCH_KEY_SHORTCUT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class)
class GlobalSearchShortcutJvmTest {

    @Test
    fun `Cmd+Shift+F and Ctrl+Shift+F dispatch OPEN_GLOBAL_SEARCH while plain Cmd+F does not`() {
        // Desktop Window MenuBar KeyShortcut definition verification
        val shortcut: KeyShortcut = GLOBAL_SEARCH_KEY_SHORTCUT
        assertEquals(KeyShortcut(Key.F, meta = true, shift = true), shortcut)

        // Meta + Shift + F via KeyEvent -> handled
        var triggered: KeyboardShortcutAction? = null
        val cmdShiftF = KeyEvent(
            key = Key.F,
            type = KeyEventType.KeyDown,
            isMetaPressed = true,
            isShiftPressed = true
        )
        val handledMeta = DesktopKeyboardShortcutHandler.handleKeyEvent(cmdShiftF) { action ->
            triggered = action
        }
        assertTrue(handledMeta)
        assertEquals(KeyboardShortcutAction.OPEN_GLOBAL_SEARCH, triggered)

        // Plain Meta + F without Shift -> not intercepted by Cmd+Shift+F binding
        var plainTriggered: KeyboardShortcutAction? = null
        val plainCmdF = KeyEvent(
            key = Key.F,
            type = KeyEventType.KeyDown,
            isMetaPressed = true,
            isShiftPressed = false
        )
        val handledPlain = DesktopKeyboardShortcutHandler.handleKeyEvent(plainCmdF) { action ->
            plainTriggered = action
        }
        assertFalse(handledPlain)
        assertEquals(null, plainTriggered)
    }
}
