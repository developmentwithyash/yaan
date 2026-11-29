package com.yaan.app.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskListKeyboardNavigatorTest {

    private val sampleKeys = listOf("dueNext", "task1", "task2")

    @Test
    fun testPressingJAndDownMovesSelectionForwardAndClampsAtEnd() {
        var selectedKey: String? = null
        var toggledKey: String? = null

        val firstMove = TaskListKeyboardNavigator.processKey(
            key = Key.J,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(firstMove)
        assertEquals("dueNext", selectedKey)
        assertNull(toggledKey)

        val secondMove = TaskListKeyboardNavigator.processKey(
            key = Key.DirectionDown,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(secondMove)
        assertEquals("task1", selectedKey)

        val thirdMove = TaskListKeyboardNavigator.processKey(
            key = Key.J,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(thirdMove)
        assertEquals("task2", selectedKey)

        // Pressing J at the last item stays clamped on "task2"
        val clampedMove = TaskListKeyboardNavigator.processKey(
            key = Key.J,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertTrue(clampedMove)
        assertEquals("task2", selectedKey)
    }

    @Test
    fun testPressingKAndUpMovesSelectionBackwardAndClampsAtStart() {
        var selectedKey: String? = "task2"

        TaskListKeyboardNavigator.processKey(
            key = Key.K,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = {}
        )
        assertEquals("task1", selectedKey)

        TaskListKeyboardNavigator.processKey(
            key = Key.DirectionUp,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = {}
        )
        assertEquals("dueNext", selectedKey)

        // Clamps at index 0
        TaskListKeyboardNavigator.processKey(
            key = Key.K,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = {}
        )
        assertEquals("dueNext", selectedKey)
    }

    @Test
    fun testSpacebarTogglesFocusedTaskAndIgnoresWhenNothingSelected() {
        var toggledKey: String? = null

        val ignoredWhenUnselected = TaskListKeyboardNavigator.processKey(
            key = Key.Spacebar,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = null,
            onSelectionChanged = {},
            onToggleTask = { toggledKey = it }
        )
        assertFalse(ignoredWhenUnselected)
        assertNull(toggledKey)

        val toggledWhenSelected = TaskListKeyboardNavigator.processKey(
            key = Key.Spacebar,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = "task1",
            onSelectionChanged = {},
            onToggleTask = { toggledKey = it }
        )
        assertTrue(toggledWhenSelected)
        assertEquals("task1", toggledKey)
    }

    @Test
    fun testShortcutsRespectTextInputFocusAndModifiersAndEmptyList() {
        var selectedKey: String? = "task1"
        var toggledKey: String? = null

        for (blockedKey in listOf(Key.J, Key.K, Key.Spacebar, Key.DirectionDown, Key.DirectionUp)) {
            val handledWhileTyping = TaskListKeyboardNavigator.processKey(
                key = blockedKey,
                eventType = KeyEventType.KeyDown,
                isTextInputFocused = true,
                hasModifier = false,
                taskKeys = sampleKeys,
                currentSelectedKey = selectedKey,
                onSelectionChanged = { selectedKey = it },
                onToggleTask = { toggledKey = it }
            )
            assertFalse(handledWhileTyping, "Key $blockedKey must not be intercepted when text input has focus")
        }
        assertEquals("task1", selectedKey)
        assertNull(toggledKey)

        // Modified chords (e.g. Cmd/Ctrl+J) should not be captured
        val handledWithModifier = TaskListKeyboardNavigator.processKey(
            key = Key.J,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = true,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertFalse(handledWithModifier)

        // KeyUp events must be ignored
        val handledKeyUp = TaskListKeyboardNavigator.processKey(
            key = Key.Spacebar,
            eventType = KeyEventType.KeyUp,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = sampleKeys,
            currentSelectedKey = selectedKey,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertFalse(handledKeyUp)

        // Empty task list must be ignored
        val handledEmpty = TaskListKeyboardNavigator.processKey(
            key = Key.J,
            eventType = KeyEventType.KeyDown,
            isTextInputFocused = false,
            hasModifier = false,
            taskKeys = emptyList(),
            currentSelectedKey = null,
            onSelectionChanged = { selectedKey = it },
            onToggleTask = { toggledKey = it }
        )
        assertFalse(handledEmpty)
    }
}
