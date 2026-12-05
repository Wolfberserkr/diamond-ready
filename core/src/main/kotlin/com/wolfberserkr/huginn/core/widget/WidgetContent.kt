package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayMetrics
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.ui.overall
import com.wolfberserkr.huginn.core.ui.statCards
import kotlin.math.roundToInt

enum class WidgetSize { SMALL, MEDIUM, LARGE }

/** Layout for a widget of the given size in dp: LARGE from 220 high, else MEDIUM from 220 wide, else SMALL. */
fun sizeFor(widthDp: Int, heightDp: Int): WidgetSize = when {
    heightDp >= 220 -> WidgetSize.LARGE
    widthDp >= 220 -> WidgetSize.MEDIUM
    else -> WidgetSize.SMALL
}

/** Everything a widget layout draws; fields a size does not show are null (or empty for [checklist]). */
data class WidgetContent(
    val score: Int?,
    val band: Band?,
    val forecast: Int?,
    val level: Int?,
    val metrics: String?,
    val stats: String?,
    val next: String?,
    val checklist: List<ChecklistItem>,
    val asOf: String?,
    val signedOut: Boolean,
    /** A snapshot exists: draw the layout (level, stats, checklist) even while today's readiness is still null. */
    val hasData: Boolean,
) {
    /** The score, or "--" before the day's sleep data has synced. */
    val scoreText: String get() = score?.toString() ?: "--"

    /** The server's band in capitals, or "WAITING" (for sleep data) when the day has no readiness yet. */
    val bandLabel: String get() = band?.wire?.uppercase() ?: if (score == null) WAITING else ""
}

private const val WAITING = "WAITING"

private const val MAX_ITEMS = 6

fun widgetContent(size: WidgetSize, s: Snapshot?, signedOut: Boolean, asOf: String?): WidgetContent {
    val today = s?.today
    val medium = size != WidgetSize.SMALL
    return WidgetContent(
        score = today?.readiness?.score,
        band = Band.parse(today?.readiness?.band),
        forecast = if (medium) today?.forecast?.score else null,
        level = s?.let { overall(it.stats)?.level },
        metrics = if (medium) metricsLine(today?.metrics) else null,
        stats = if (medium) s?.let { statsLine(it) } else null,
        next = if (medium) today?.checklist?.firstOrNull { it.group == "training" && !it.done }?.label else null,
        checklist = if (size == WidgetSize.LARGE) {
            (today?.checklist.orEmpty()).sortedBy { it.done }.take(MAX_ITEMS) // sortedBy is stable
        } else {
            emptyList()
        },
        asOf = asOf,
        signedOut = signedOut,
        hasData = s != null,
    )
}

private fun statsLine(s: Snapshot): String? =
    statCards(s.stats).takeIf { it.isNotEmpty() }?.joinToString(" ") { "${it.key.uppercase()} ${it.level}" }

private fun metricsLine(m: DayMetrics?): String? {
    if (m == null) return null
    val parts = listOfNotNull(
        m.hrv?.let { "HRV ${it.roundToInt()}" },
        m.sleepH?.let { "Sleep ${sleepLabel(it)}" },
        m.bodyBattery?.let { "BB ${it.roundToInt()}" },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Rounds to whole minutes first, so 6.999 h is "7h00" rather than "6h60". */
private fun sleepLabel(hours: Double): String {
    val total = (hours * 60).roundToInt()
    return "${total / 60}h${(total % 60).toString().padStart(2, '0')}"
}
