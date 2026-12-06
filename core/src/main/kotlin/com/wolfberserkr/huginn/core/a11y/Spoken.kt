package com.wolfberserkr.huginn.core.a11y

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.core.ui.StatCard
import com.wolfberserkr.huginn.core.ui.TrendRange
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// What TalkBack reads for Huginn's custom-drawn and animated parts. Always final values, never mid-animation ones,
// and words rather than symbols ("about", not "~").

private val ETA_SPOKEN = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

private fun percent(progress: Float): Int = (progress.coerceIn(0f, 1f) * 100).roundToInt()

/** "Readiness 72 of 100, ready", plus ", calibrating". An unknown band falls back to the band for the score. */
fun dialSpoken(r: Readiness): String {
    val band = Band.parse(r.band) ?: Band.forScore(r.score)
    return "Readiness ${r.score} of 100, ${band.wire}" + if (r.calibrating) ", calibrating" else ""
}

/** Today's forecast card: "Tomorrow 65 of 100, moderate", read once with the final score. */
fun forecastSpoken(f: Forecast): String =
    "Tomorrow ${f.score} of 100, ${(Band.parse(f.band) ?: Band.forScore(f.score)).wire}"

/** "Strength, level 12, 40 percent to level 13", plus ", fading" and ", next level about 13 December". */
fun statSpoken(card: StatCard): String = buildString {
    append("${card.label}, level ${card.level}, ${percent(card.progress)} percent to level ${card.level + 1}")
    if (card.fading) append(", fading")
    card.eta?.let { runCatching { LocalDate.parse(it).format(ETA_SPOKEN) }.getOrNull() }?.let { append(", next level about $it") }
}

/** "Overall level 14, 67 percent to level 15". */
fun overallSpoken(card: StatCard): String =
    "Overall level ${card.level}, ${percent(card.progress)} percent to level ${card.level + 1}"

/** The stat hexagon as one sentence: "Stat shape: Strength 12, Endurance 9, ...". */
fun hexagonSpoken(cards: List<StatCard>): String =
    if (cards.isEmpty()) "Stat shape: no stats yet" else "Stat shape: " + cards.joinToString(", ") { "${it.label} ${it.level}" }

private fun rangeSpoken(range: TrendRange) = "last ${range.days} days"

/**
 * A sparkline: "HRV, last 30 days: latest 58, lowest 49, highest 66", or the chart's [empty] text. Nulls are gaps.
 * Numbers use [locale], the same default locale the chart formats its own number with, so "7,5" reads as shown.
 */
fun seriesSpoken(
    label: String,
    range: TrendRange,
    values: List<Double?>,
    fmt: String,
    empty: String,
    locale: Locale = Locale.getDefault(),
): String {
    val v = values.filterNotNull()
    val head = "$label, ${rangeSpoken(range)}: "
    if (v.isEmpty()) return head + empty.ifBlank { "no data" }
    fun f(x: Double) = String.format(locale, fmt, x)
    return head + "latest ${f(v.last())}, lowest ${f(v.min())}, highest ${f(v.max())}"
}

/** "Readiness, last 30 days: average 68, latest 72, lowest 51, highest 85", or "...: no data". */
fun readinessChartSpoken(range: TrendRange, values: List<Int?>): String {
    val v = values.filterNotNull()
    val head = "Readiness, ${rangeSpoken(range)}: "
    if (v.isEmpty()) return head + "no data"
    return head + "average ${v.average().roundToInt()}, latest ${v.last()}, lowest ${v.min()}, highest ${v.max()}"
}

/** A checklist row's state: "saving" while the tick is in flight, else "done" or "not done". */
fun checkState(done: Boolean, pending: Boolean): String = when {
    pending -> "saving"
    done -> "done"
    else -> "not done"
}

private fun unit(n: String, one: String) = "$n " + if (n == "1") one else "${one}s"

/** A shift widget line in words: "3h 20m" -> "3 hours 20 minutes", " · " -> ", ", "21:00–05:00" -> "21:00 to 05:00". */
private fun spokenLine(line: String): String = line
    .replace(Regex("""(\d+)h\b""")) { unit(it.groupValues[1], "hour") }
    .replace(Regex("""(\d+)m\b""")) { unit(it.groupValues[1], "minute") }
    .replace(" · ", ", ")
    .replace("–", " to ")

/** The next-shift widget's two lines as one sentence, ending with what a tap does. */
fun shiftSpoken(first: String, second: String): String =
    listOf(first, second).filter { it.isNotBlank() }.joinToString("") { spokenLine(it) + ". " } + "Opens Huginn."
