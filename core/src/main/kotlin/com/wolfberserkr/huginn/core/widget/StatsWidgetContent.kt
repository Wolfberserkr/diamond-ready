package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.ui.overall
import com.wolfberserkr.huginn.core.ui.statCards

/** One stat on the stats widget: its three-letter [tag] ("STR"), level, 0..1 progress to the next level, fading. */
data class StatCell(val tag: String, val level: Int, val progress: Float, val fading: Boolean)

/** What the stats widget draws, plus the one sentence TalkBack reads for it. */
data class StatsWidgetContent(
    val signedOut: Boolean,
    /** At least one of the six stats has a row. */
    val hasData: Boolean,
    val cells: List<StatCell>,
    val overall: Int?,
    val description: String,
)

private const val SIGN_IN = "Sign in to Huginn"
private const val NO_DATA = "No data yet"

/** The wide (4x2) layout from 250 dp wide; narrower is the 3x2 grid alone. */
fun isWide(widthDp: Int): Boolean = widthDp >= 250

/** The six stats in fixed order STR..ORD (missing rows skipped) and the overall level. */
fun statsWidgetContent(s: Snapshot?, signedOut: Boolean): StatsWidgetContent {
    val cards = s?.let { statCards(it.stats) }.orEmpty()
    val level = s?.let { overall(it.stats)?.level }
    val cells = cards.map { StatCell(it.key.uppercase(), it.level, it.progress, it.fading) }
    val description = when {
        signedOut -> SIGN_IN
        cards.isEmpty() -> "Huginn stats. $NO_DATA"
        else -> buildString {
            append("Huginn stats. ")
            level?.let { append("Overall level $it. ") }
            append(cards.joinToString(", ") { "${it.label} ${it.level}" + if (it.fading) " fading" else "" })
            append(". Opens Stats.")
        }
    }
    return StatsWidgetContent(signedOut, cards.isNotEmpty(), cells, level, description)
}

/** The Huginn widget as one sentence: "Readiness 72, ready. Tomorrow 65. Level 14. Opens Huginn." */
fun WidgetContent.spoken(): String = when {
    signedOut -> SIGN_IN
    !hasData -> NO_DATA
    else -> buildString {
        append(score?.let { s -> "Readiness $s" + (band?.let { ", ${it.wire}" } ?: "") } ?: ("Readiness waiting for sleep data" + (expected?.let { ", expected $it" } ?: "")))
        append(". ")
        forecast?.let { append("Tomorrow $it. ") }
        level?.let { append("Level $it. ") }
        // The large widget's "All done for today" line is hidden behind this description, so say it here.
        if (allDone) append("All done for today. ")
        append("Opens Huginn.")
    }
}
