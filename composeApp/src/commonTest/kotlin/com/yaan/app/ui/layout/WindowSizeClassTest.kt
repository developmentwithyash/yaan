package com.yaan.app.ui.layout

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowSizeClassTest {

    @Test
    fun widthBelow600DpResolvesToCompact() {
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass((-10).dp))
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass(0.dp))
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass(375.dp))
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass(440.dp))
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass(599.dp))
        assertEquals(WindowWidthSizeClass.Compact, calculateWindowWidthSizeClass(599.9f.dp))
    }

    @Test
    fun widthFrom600To839DpResolvesToMedium() {
        assertEquals(WindowWidthSizeClass.Medium, calculateWindowWidthSizeClass(600.dp))
        assertEquals(WindowWidthSizeClass.Medium, calculateWindowWidthSizeClass(720.dp))
        assertEquals(WindowWidthSizeClass.Medium, calculateWindowWidthSizeClass(768.dp))
        assertEquals(WindowWidthSizeClass.Medium, calculateWindowWidthSizeClass(839.dp))
        assertEquals(WindowWidthSizeClass.Medium, calculateWindowWidthSizeClass(839.9f.dp))
    }

    @Test
    fun widthAtOrAbove840DpResolvesToExpanded() {
        assertEquals(WindowWidthSizeClass.Expanded, calculateWindowWidthSizeClass(840.dp))
        assertEquals(WindowWidthSizeClass.Expanded, calculateWindowWidthSizeClass(1024.dp))
        assertEquals(WindowWidthSizeClass.Expanded, calculateWindowWidthSizeClass(1280.dp))
        assertEquals(WindowWidthSizeClass.Expanded, calculateWindowWidthSizeClass(1440.dp))
    }

    @Test
    fun adaptiveColumnCountScalesBySizeClass() {
        assertEquals(1, WindowWidthSizeClass.Compact.recommendedColumns)
        assertEquals(2, WindowWidthSizeClass.Medium.recommendedColumns)
        assertEquals(3, WindowWidthSizeClass.Expanded.recommendedColumns)
    }
}
