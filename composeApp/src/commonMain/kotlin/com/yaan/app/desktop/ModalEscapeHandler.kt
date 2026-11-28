package com.yaan.app.desktop

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Reusable Escape-key dismissal handler for modals, dialogs, and sheets on Desktop JVM.
 */
object ModalEscapeHandler {

    fun handleKey(
        key: Key,
        eventType: KeyEventType,
        isModalOpen: Boolean = true,
        onDismissRequest: () -> Unit
    ): Boolean {
        if (!isModalOpen) return false
        if (eventType != KeyEventType.KeyDown || key != Key.Escape) return false

        onDismissRequest()
        return true
    }

    fun handleKeyEvent(
        event: KeyEvent,
        isModalOpen: Boolean = true,
        onDismissRequest: () -> Unit
    ): Boolean {
        return handleKey(
            key = event.key,
            eventType = event.type,
            isModalOpen = isModalOpen,
            onDismissRequest = onDismissRequest
        )
    }
}

/**
 * Intercepts [Key.Escape] via [onKeyEvent] on modal containers and invokes [onDismissRequest].
 */
fun Modifier.dismissOnEscape(
    enabled: Boolean = true,
    onDismissRequest: () -> Unit
): Modifier = onKeyEvent { event ->
    ModalEscapeHandler.handleKeyEvent(
        event = event,
        isModalOpen = enabled,
        onDismissRequest = onDismissRequest
    )
}
