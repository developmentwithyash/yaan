package com.yaan.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Motion and Choreography Tokens for Executive Kinetic Minimalism
 * Fluid, physics-based micro-interactions without gratuitous latency.
 */
@Immutable
data class YaanMotion(
    // Durations in milliseconds
    val instantMs: Int = 80,
    val fastMs: Int = 150,
    val normalMs: Int = 250,
    val emphasizedMs: Int = 400,
    val orbitalCycleMs: Int = 2400,

    // Easings
    val standardEasing: Easing = FastOutSlowInEasing,
    val exitEasing: Easing = LinearOutSlowInEasing,
    val kineticSpring: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f),
    val gentleDecel: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f),
) {
    fun withReducedMotion(enabled: Boolean): YaanMotion =
        if (!enabled) this else copy(
            instantMs = 0,
            fastMs = 0,
            normalMs = 0,
            emphasizedMs = 0,
            orbitalCycleMs = 0,
        )
}

/**
 * Accessibility motion policy provider returning instant/zero-bounce animation specs when enabled (#160).
 */
@Immutable
data class ReducedMotionConfig(
    val isEnabled: Boolean = false,
    val motion: YaanMotion = YaanMotion(),
) {
    val activeMotion: YaanMotion
        get() = motion.withReducedMotion(isEnabled)

    fun resolveDurationMs(durationMs: Int): Int =
        if (isEnabled) 0 else durationMs.coerceAtLeast(0)

    fun <T> tweenSpec(
        durationMs: Int = motion.normalMs,
        easing: Easing = motion.standardEasing,
    ): TweenSpec<T> = tween(
        durationMillis = resolveDurationMs(durationMs),
        easing = easing,
    )

    fun <T> springSpec(
        dampingRatio: Float = Spring.DampingRatioMediumBouncy,
        stiffness: Float = Spring.StiffnessMedium,
    ): SpringSpec<T> = if (isEnabled) {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = REDUCED_MOTION_SPRING_STIFFNESS,
        )
    } else {
        spring(
            dampingRatio = dampingRatio,
            stiffness = stiffness,
        )
    }

    companion object {
        const val REDUCED_MOTION_SPRING_STIFFNESS: Float = 10_000f
    }
}

val LocalReducedMotion = staticCompositionLocalOf { ReducedMotionConfig(isEnabled = false) }
