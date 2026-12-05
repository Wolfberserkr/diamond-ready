package com.wolfberserkr.huginn.core.ui

import kotlin.math.ceil
import kotlin.math.max

/** One hexagon corner: [value] is level + progress toward the next level. */
data class HexAxis(val tag: String, val value: Float, val fading: Boolean)

/** The six stat axes in stat order and the outer ring of the scale, in whole levels. */
data class Hexagon(val axes: List<HexAxis>, val scaleMax: Int)

private const val MIN_SCALE = 5

/** Hexagon for the stat cards (from [statCards]); null when there are none. */
fun hexagon(cards: List<StatCard>): Hexagon? {
    if (cards.isEmpty()) return null
    val axes = cards.map { HexAxis(it.key.take(3).uppercase(), it.level + it.progress, it.fading) }
    return Hexagon(axes, max(MIN_SCALE, ceil(axes.maxOf { it.value }).toInt()))
}
