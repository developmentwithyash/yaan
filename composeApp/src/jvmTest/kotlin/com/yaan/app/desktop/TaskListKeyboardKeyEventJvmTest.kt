package com.yaan.app.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class)
class TaskListKeyboardKeyEventJvmTest {

    private val tasks = listOf("1", "2", "3")

    @Test
    fun jvmKeyEventsNavigateJAndKAndToggleWithSpace() {
        var selectedKey: String? = null
        var toggledKey: String? = null

        val moveNextHandled = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.J, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = false,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(moveNextHandled)
        assertEquals("1", selectedKey)

        val moveSecondHandled = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.DirectionDown, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = false,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(moveSecondHandled)
        assertEquals("2", selectedKey)

        val toggleHandled = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.Spacebar, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = false,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(toggleHandled)
        assertEquals("2", toggledKey)

        val movePrevHandled = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.K, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = false,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(movePrevHandled)
        assertEquals("1", selectedKey)
    }

    @Test
    fun jvmTextInputFocusBlocksAllTaskNavigationShortcuts() {
        var selectedKey: String? = "1"
        var toggledKey: String? = null

        val jBlocked = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.J, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = true,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        val spaceBlocked = TaskListKeyboardNavigator.handleKeyEvent(
            event = KeyEvent(key = Key.Spacebar, type = KeyEventType.KeyDown),
            taskKeys = tasks,
            currentSelectedKey = selectedKey,
            isTextInputFocused = true,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )

        assertFalse(jBlocked)
        assertFalse(spaceBlocked)
        assertEquals("1", selectedKey)
        assertNull(toggledKey)
    }
}
