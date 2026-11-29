package com.yaan.app.desktop

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Keyboard navigation commands supported by interactive task lists.
 */
enum class TaskListKeyCommand {
    MOVE_NEXT,
    MOVE_PREVIOUS,
    TOGGLE_SELECTED
}

/**
 * Keyboard navigation processor for task lists (Issue #76):
 * - `J` / `ArrowDown` moves focus to the next task.
 * - `K` / `ArrowUp` moves focus to the previous task.
 * - `Spacebar` toggles completion on the focused task.
 *
 * Ignores shortcuts whenever a text input is focused or modifier chords are held
 * so typing in notes, quick capture, or fast-action fields is never hijacked.
 */
object TaskListKeyboardNavigator {

    /**
     * Evaluates a key press against [taskKeys] and [currentSelectedKey].
     * Returns `true` if the key event was consumed.
     */
    fun processKey(
        key: Key,
        eventType: KeyEventType,
        isTextInputFocused: Boolean,
        hasModifier: Boolean = false,
        taskKeys: List<String>,
        currentSelectedKey: String?,
        onSelectionChanged: (String) -> Unit,
        onToggleTask: (String) -> Unit
    ): Boolean {
        if (eventType != KeyEventType.KeyDown) return false
        if (isTextInputFocused || hasModifier || taskKeys.isEmpty()) return false

        val command = when (key) {
            Key.J, Key.DirectionDown -> TaskListKeyCommand.MOVE_NEXT
            Key.K, Key.DirectionUp -> TaskListKeyCommand.MOVE_PREVIOUS
            Key.Spacebar -> TaskListKeyCommand.TOGGLE_SELECTED
            else -> return false
        }

        val currentIndex = currentSelectedKey?.let { taskKeys.indexOf(it) }?.takeIf { it >= 0 }

        return when (command) {
            TaskListKeyCommand.MOVE_NEXT -> {
                val nextIndex = if (currentIndex == null) 0 else (currentIndex + 1).coerceAtMost(taskKeys.lastIndex)
                onSelectionChanged(taskKeys[nextIndex])
                true
            }
            TaskListKeyCommand.MOVE_PREVIOUS -> {
                val prevIndex = if (currentIndex == null) 0 else (currentIndex - 1).coerceAtLeast(0)
                onSelectionChanged(taskKeys[prevIndex])
                true
            }
            TaskListKeyCommand.TOGGLE_SELECTED -> {
                if (currentIndex == null) {
                    false
                } else {
                    onToggleTask(taskKeys[currentIndex])
                    true
                }
            }
        }
    }

    /**
     * Compose [KeyEvent] entrypoint delegating to [processKey].
     */
    fun handleKeyEvent(
        event: KeyEvent,
        taskKeys: List<String>,
        currentSelectedKey: String?,
        isTextInputFocused: Boolean,
        onSelectionChanged: (String) -> Unit,
        onToggleTask: (String) -> Unit
    ): Boolean {
        val hasModifier = event.isCtrlPressed || event.isMetaPressed || event.isAltPressed
        return processKey(
            key = event.key,
            eventType = event.type,
            isTextInputFocused = isTextInputFocused,
            hasModifier = hasModifier,
            taskKeys = taskKeys,
            currentSelectedKey = currentSelectedKey,
            onSelectionChanged = onSelectionChanged,
            onToggleTask = onToggleTask
        )
    }
}

/**
 * Attaches J/K/Arrow task list navigation and Spacebar completion toggling.
 */
fun Modifier.taskListKeyboardNavigation(
    taskKeys: List<String>,
    currentSelectedKey: String?,
    isTextInputFocused: Boolean,
    onSelectionChanged: (String) -> Unit,
    onToggleTask: (String) -> Unit
): Modifier = onKeyEvent { event ->
    TaskListKeyboardNavigator.handleKeyEvent(
        event = event,
        taskKeys = taskKeys,
        currentSelectedKey = currentSelectedKey,
        isTextInputFocused = isTextInputFocused,
        onSelectionChanged = onSelectionChanged,
        onToggleTask = onToggleTask
    )
}
