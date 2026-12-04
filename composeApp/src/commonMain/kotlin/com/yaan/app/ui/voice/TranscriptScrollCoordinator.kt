package com.yaan.app.ui.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TranscriptScrollState(
    val isAutoScrollEnabled: Boolean = true,
    val isUserPaused: Boolean = false,
    val hasUnreadContent: Boolean = false,
    val distanceFromBottomPx: Int = 0,
)

/**
 * Coordinates auto-scroll-to-bottom behavior for live transcription feeds while respecting
 * manual user scroll-up pauses until re-anchored at the bottom (Issue #172).
 */
class TranscriptScrollCoordinator(
    val bottomThresholdPx: Int = DEFAULT_BOTTOM_THRESHOLD_PX,
) {
    init {
        require(bottomThresholdPx >= 0) {
            "bottomThresholdPx must be non-negative, was $bottomThresholdPx"
        }
    }

    private val _state = MutableStateFlow(TranscriptScrollState())
    val state: StateFlow<TranscriptScrollState> = _state.asStateFlow()

    private var lastScrollOffset: Int = 0
    private var lastMaxScrollOffset: Int = 0

    fun distanceFromBottom(scrollOffset: Int, maxScrollOffset: Int): Int {
        val clampedMax = maxScrollOffset.coerceAtLeast(0)
        val clampedOffset = scrollOffset.coerceAtLeast(0)
        return (clampedMax - clampedOffset).coerceAtLeast(0)
    }

    fun isNearBottom(scrollOffset: Int, maxScrollOffset: Int): Boolean =
        distanceFromBottom(scrollOffset, maxScrollOffset) <= bottomThresholdPx

    fun onScrollChanged(
        scrollOffset: Int,
        maxScrollOffset: Int,
        isUserDragging: Boolean = false,
    ): TranscriptScrollState {
        val clampedMax = maxScrollOffset.coerceAtLeast(0)
        val clampedOffset = scrollOffset.coerceIn(0, clampedMax)
        val distance = distanceFromBottom(clampedOffset, clampedMax)
        val nearBottom = distance <= bottomThresholdPx
        val scrolledUpManually = !nearBottom && (
            isUserDragging ||
                (clampedOffset < lastScrollOffset && clampedMax >= lastMaxScrollOffset)
            )

        val current = _state.value
        val next = when {
            nearBottom -> TranscriptScrollState(
                isAutoScrollEnabled = true,
                isUserPaused = false,
                hasUnreadContent = false,
                distanceFromBottomPx = distance,
            )
            scrolledUpManually -> current.copy(
                isAutoScrollEnabled = false,
                isUserPaused = true,
                distanceFromBottomPx = distance,
            )
            else -> current.copy(
                distanceFromBottomPx = distance,
            )
        }

        lastScrollOffset = clampedOffset
        lastMaxScrollOffset = clampedMax
        _state.value = next
        return next
    }

    fun onContentAppended(maxScrollOffset: Int): Int? {
        val target = maxScrollOffset.coerceAtLeast(0)
        val current = _state.value
        lastMaxScrollOffset = target

        return if (current.isAutoScrollEnabled) {
            lastScrollOffset = target
            _state.value = current.copy(
                isAutoScrollEnabled = true,
                isUserPaused = false,
                hasUnreadContent = false,
                distanceFromBottomPx = 0,
            )
            target
        } else {
            _state.value = current.copy(
                hasUnreadContent = true,
                distanceFromBottomPx = distanceFromBottom(lastScrollOffset, target),
            )
            null
        }
    }

    fun resumeAutoScroll(maxScrollOffset: Int): Int {
        val target = maxScrollOffset.coerceAtLeast(0)
        lastScrollOffset = target
        lastMaxScrollOffset = target
        _state.value = TranscriptScrollState(
            isAutoScrollEnabled = true,
            isUserPaused = false,
            hasUnreadContent = false,
            distanceFromBottomPx = 0,
        )
        return target
    }

    companion object {
        const val DEFAULT_BOTTOM_THRESHOLD_PX: Int = 24
    }
}
