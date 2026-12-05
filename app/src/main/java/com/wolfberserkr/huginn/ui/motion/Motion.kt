package com.wolfberserkr.huginn.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

/**
 * Timings for Huginn's watch-like motion. Compose scales every duration by the system animator scale,
 * so "Remove animations" (scale 0) shows final states with no motion.
 */
object Motion {
    const val TAB_MS = 200
    const val SWEEP_MS = 600
    const val BAR_MS = 500
    const val BAR_STAGGER_MS = 30
    const val POP_MS = 150
    /** Banner slide in/out. */
    const val BANNER_SLIDE_MS = SWEEP_MS / 2
    const val BANNER_HOLD_MS = 3000L
}

/** 0 -> 1 once each time the caller enters composition (each time its screen opens). */
@Composable
fun rememberEntrance(durationMs: Int = Motion.SWEEP_MS, delayMs: Int = 0): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMs, delayMs, FastOutSlowInEasing))
    }
    return progress.asState()
}

/** [target], gliding from the previous value whenever it changes (e.g. after a refresh). */
@Composable
fun animatedValue(target: Float, durationMs: Int = Motion.SWEEP_MS): Float {
    val v by animateFloatAsState(target, tween(durationMs, easing = FastOutSlowInEasing), label = "value")
    return v
}

/** A count-up numeral. */
fun countText(value: Float): String = value.roundToInt().toString()
