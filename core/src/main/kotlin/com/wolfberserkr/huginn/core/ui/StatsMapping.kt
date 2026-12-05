package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.StatRow

/** One stat (or the overall level) ready to draw. [progress] is 0..1 toward the next level. */
data class StatCard(val key: String, val label: String, val level: Int, val progress: Float, val fading: Boolean, val eta: String?)

internal val STAT_ORDER = listOf(
    "str" to "Strength",
    "end" to "Endurance",
    "rec" to "Recovery",
    "dis" to "Discipline",
    "phy" to "Physique",
    "ord" to "Order",
)

/** Full stat name for a stat key ("str" -> "Strength"), or null for an unknown key. */
fun statName(key: String): String? = STAT_ORDER.firstOrNull { it.first == key }?.second

/** Total XP to reach level n is k·(n−1)·(n+2); progress is the share of the way from level L to L+1. */
private fun card(row: StatRow, label: String, k: Int): StatCard {
    val l = row.level.coerceAtLeast(1)
    val start = k.toDouble() * (l - 1) * (l + 2)
    val end = k.toDouble() * l * (l + 3)
    val progress = ((row.xp - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()
    return StatCard(row.stat, label, row.level, progress, row.fading, row.nextLevelEta)
}

/** The six stat cards in fixed order STR, END, REC, DIS, PHY, ORD; stats with no row are skipped. */
fun statCards(stats: List<StatRow>, k: Int = 25): List<StatCard> =
    STAT_ORDER.mapNotNull { (key, label) -> stats.firstOrNull { it.stat == key }?.let { card(it, label, k) } }

/** The overall level card from the `all` row (six stats, so k × 6). */
fun overall(stats: List<StatRow>, k: Int = 25): StatCard? =
    stats.firstOrNull { it.stat == "all" }?.let { card(it, "LVL", k * 6) }
