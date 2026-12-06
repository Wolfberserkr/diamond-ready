package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.today.expectedToday
import com.wolfberserkr.huginn.core.ui.overall

enum class WidgetSize { SMALL, MEDIUM, LARGE }

/** Layout for a widget of the given size in dp: LARGE from 220 high, else MEDIUM from 220 wide, else SMALL. */
fun sizeFor(widthDp: Int, heightDp: Int): WidgetSize = when {
    heightDp >= 220 -> WidgetSize.LARGE
    widthDp >= 220 -> WidgetSize.MEDIUM
    else -> WidgetSize.SMALL
}

/**
 * What a widget layout draws. The widget stays glanceable: SMALL is the score; MEDIUM adds tomorrow's forecast
 * and the overall level; LARGE adds up to [MAX_ITEMS] unfinished checklist items. Details live in the app.
 * Fields a size does not show are null (or empty for [checklist]).
 */
data class WidgetContent(
    val score: Int?,
    val band: Band?,
    val forecast: Int?,
    val level: Int?,
    val checklist: List<ChecklistItem>,
    /** LARGE only: the day has checklist items and every one is done. */
    val allDone: Boolean,
    val signedOut: Boolean,
    /** A snapshot exists: draw the layout even while today's readiness is still null. */
    val hasData: Boolean,
    /** While [score] waits for sleep data: yesterday's forecast for today, shown muted as "EXPECTED". */
    val expected: Int? = null,
) {
    /** The score; while it waits for sleep data, the expected score, else "--". */
    val scoreText: String get() = (score ?: expected)?.toString() ?: "--"

    val forecastText: String get() = forecast?.toString() ?: "--"

    /** The server's band in capitals, or "WAITING" (for sleep data) when the day has no readiness yet. */
    val bandLabel: String get() = band?.wire?.uppercase() ?: if (score != null) "" else if (expected != null) EXPECTED else WAITING

    /** The score as a 0..1 fraction for the zone bar; 0 when there is no score. */
    val scoreProgress: Float get() = ((score ?: expected ?: 0) / 100f).coerceIn(0f, 1f)
}

private const val WAITING = "WAITING"
private const val EXPECTED = "EXPECTED"

private const val MAX_ITEMS = 4

fun widgetContent(size: WidgetSize, s: Snapshot?, signedOut: Boolean): WidgetContent {
    val today = s?.today
    val medium = size != WidgetSize.SMALL
    val large = size == WidgetSize.LARGE
    val items = today?.checklist.orEmpty()
    return WidgetContent(
        score = today?.readiness?.score,
        band = Band.parse(today?.readiness?.band),
        forecast = if (medium) today?.forecast?.score else null,
        level = if (medium) s?.let { overall(it.stats)?.level } else null,
        checklist = if (large) items.filterNot { it.done }.take(MAX_ITEMS) else emptyList(),
        allDone = large && items.isNotEmpty() && items.all { it.done },
        signedOut = signedOut,
        hasData = s != null,
        expected = expectedToday(s)?.score,
    )
}
