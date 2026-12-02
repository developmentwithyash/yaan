package com.yaan.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReducedMotionConfigTest {

    @Test
    fun `ReducedMotionConfig returns normal specs when disabled and zero-duration bounce-free specs when enabled`() {
        val motion = YaanMotion()
        val standard = ReducedMotionConfig(isEnabled = false, motion = motion)

        assertFalse(standard.isEnabled)
        assertEquals(250, standard.resolveDurationMs(motion.normalMs))
        val normalTween = assertIs<TweenSpec<Float>>(standard.tweenSpec<Float>(durationMs = motion.normalMs))
        assertEquals(250, normalTween.durationMillis)

        val reduced = ReducedMotionConfig(isEnabled = true, motion = motion)
        assertTrue(reduced.isEnabled)
        assertEquals(0, reduced.resolveDurationMs(motion.normalMs))
        assertEquals(0, reduced.resolveDurationMs(motion.emphasizedMs))

        val reducedTween = assertIs<TweenSpec<Float>>(reduced.tweenSpec<Float>(durationMs = motion.normalMs))
        assertEquals(0, reducedTween.durationMillis)

        val reducedSpring = assertIs<SpringSpec<Float>>(reduced.springSpec<Float>())
        assertEquals(Spring.DampingRatioNoBouncy, reducedSpring.dampingRatio)
        assertTrue(reducedSpring.stiffness >= 10_000f)

        val adjustedMotion = motion.withReducedMotion(enabled = true)
        assertEquals(0, adjustedMotion.instantMs)
        assertEquals(0, adjustedMotion.fastMs)
        assertEquals(0, adjustedMotion.normalMs)
        assertEquals(0, adjustedMotion.emphasizedMs)
    }
}
