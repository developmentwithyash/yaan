package com.yaan.app.ui.layout

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 adaptive horizontal window size breakpoints for YAAN multiplatform layouts.
 */
enum class WindowWidthSizeClass(val recommendedColumns: Int) {
    Compact(recommendedColumns = 1),
    Medium(recommendedColumns = 2),
    Expanded(recommendedColumns = 3),
}

private val COMPACT_WIDTH_BREAKPOINT = 600.dp
private val MEDIUM_WIDTH_BREAKPOINT = 840.dp

/**
 * Maps a window width in [Dp] to a [WindowWidthSizeClass] using standard Material 3 thresholds:
 * - width < 600.dp -> [WindowWidthSizeClass.Compact]
 * - 600.dp <= width < 840.dp -> [WindowWidthSizeClass.Medium]
 * - width >= 840.dp -> [WindowWidthSizeClass.Expanded]
 */
fun calculateWindowWidthSizeClass(windowWidthDp: Dp): WindowWidthSizeClass {
    return when {
        windowWidthDp < COMPACT_WIDTH_BREAKPOINT -> WindowWidthSizeClass.Compact
        windowWidthDp < MEDIUM_WIDTH_BREAKPOINT -> WindowWidthSizeClass.Medium
        else -> WindowWidthSizeClass.Expanded
    }
}

val LocalWindowWidthSizeClass = staticCompositionLocalOf { WindowWidthSizeClass.Compact }
