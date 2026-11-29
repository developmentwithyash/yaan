package com.yaan.app.desktop

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Coordinates cyclic Tab / Shift+Tab focus traversal within modal dialog boundaries (#146).
 */
class ModalFocusTrapCoordinator(
    private val focusTargetIds: List<String>,
) {
    init {
        require(focusTargetIds.isNotEmpty()) { "ModalFocusTrapCoordinator requires at least one focus target" }
    }

    var currentIndex: Int = 0
        private set

    val currentTargetId: String
        get() = focusTargetIds[currentIndex]

    fun moveFocusNext(): String {
        currentIndex = (currentIndex + 1) % focusTargetIds.size
        return currentTargetId
    }

    fun moveFocusPrevious(): String {
        currentIndex = (currentIndex - 1 + focusTargetIds.size) % focusTargetIds.size
        return currentTargetId
    }

    fun focusAt(index: Int): String {
        require(index in focusTargetIds.indices) { "Index $index out of modal focus bounds 0..${focusTargetIds.lastIndex}" }
        currentIndex = index
        return currentTargetId
    }

    fun handleTabKey(
        key: Key,
        eventType: KeyEventType,
        isShiftPressed: Boolean,
        isModalOpen: Boolean = true,
    ): Boolean {
        if (!isModalOpen || eventType != KeyEventType.KeyDown || key != Key.Tab) return false
        if (isShiftPressed) moveFocusPrevious() else moveFocusNext()
        return true
    }
}

/**
 * Focus trap handler preventing Tab navigation from leaving active modal dialogs (#146).
 */
object ModalFocusTrap {

    fun processTabKey(
        key: Key,
        eventType: KeyEventType,
        isShiftPressed: Boolean,
        isModalOpen: Boolean = true,
        focusManager: FocusManager,
        coordinator: ModalFocusTrapCoordinator? = null,
    ): Boolean {
        if (!isModalOpen || eventType != KeyEventType.KeyDown || key != Key.Tab) return false
        val direction = if (isShiftPressed) FocusDirection.Previous else FocusDirection.Next
        coordinator?.handleTabKey(key, eventType, isShiftPressed, isModalOpen = true)
        focusManager.moveFocus(direction)
        return true
    }

    fun handleKeyEvent(
        event: KeyEvent,
        isModalOpen: Boolean = true,
        focusManager: FocusManager,
        coordinator: ModalFocusTrapCoordinator? = null,
    ): Boolean = processTabKey(
        key = event.key,
        eventType = event.type,
        isShiftPressed = event.isShiftPressed,
        isModalOpen = isModalOpen,
        focusManager = focusManager,
        coordinator = coordinator,
    )
}

/**
 * Groups modal focusable descendants and traps Tab / Shift+Tab focus movement while enabled (#146).
 */
fun Modifier.modalFocusTrap(
    enabled: Boolean = true,
    coordinator: ModalFocusTrapCoordinator? = null,
): Modifier = composed {
    val focusManager = LocalFocusManager.current
    this
        .focusGroup()
        .onPreviewKeyEvent { event ->
            ModalFocusTrap.handleKeyEvent(
                event = event,
                isModalOpen = enabled,
                focusManager = focusManager,
                coordinator = coordinator,
            )
        }
}
