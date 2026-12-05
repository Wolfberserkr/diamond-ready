package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.DayRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the Trends screen shows; the app always fetches 90 days and slices. Forecast rings are hidden at 90D. */
enum class TrendRange(val days: Int, val label: String) {
    D7(7, "7D"), D30(30, "30D"), D90(90, "90D");

    val showRings: Boolean get() = this != D90
}

/** The newest [TrendRange.days] points (all of them when there are fewer). Points are oldest first. */
fun List<TrendPoint>.inRange(range: TrendRange): List<TrendPoint> = takeLast(range.days)

// ---- forecast hit rate ----

data class HitRate(val meanMiss: Int, val within5Pct: Int, val pairs: Int)

private const val MIN_PAIRS = 3
private const val WITHIN = 5

/** Days with both a readiness score and that day's forecast; null below 3 such days. */
fun hitRate(points: List<TrendPoint>): HitRate? {
    val misses = points.mapNotNull { p -> if (p.readiness != null && p.forecastForThisDay != null) abs(p.readiness - p.forecastForThisDay) else null }
    if (misses.size < MIN_PAIRS) return null
    return HitRate(
        meanMiss = misses.average().roundToInt(),
        within5Pct = (misses.count { it <= WITHIN } * 100.0 / misses.size).roundToInt(),
        pairs = misses.size,
    )
}

fun hitRateText(h: HitRate?): String =
    if (h == null) "Forecast: not enough days yet" else "Forecast: off by ${h.meanMiss} on average · ${h.within5Pct}% within $WITHIN points"

// ---- habit line ----

data class HabitLine(val streak: Int, val pctDone: Int?)

private const val STREAK_SHARE = 0.8

private fun DayRow.qualifies(): Boolean =
    checklist.isNotEmpty() && checklist.count { it.done } >= STREAK_SHARE * checklist.size

/**
 * [history] is newest first and its first row is today. The streak counts consecutive qualifying days (≥ 80% of
 * items done) back from yesterday; today joins once it qualifies. A missing date or an empty checklist ends it.
 * `pctDone` is items ticked ÷ all items over the newest [range] rows; null when the range has no items.
 */
fun habitLine(history: List<DayRow>, range: TrendRange): HabitLine {
    var streak = 0
    val first = history.firstOrNull()
    if (first != null) {
        val todayIn = first.qualifies()
        var expected = LocalDate.parse(first.localDate).let { if (todayIn) it else it.minusDays(1) }
        for (row in if (todayIn) history else history.drop(1)) {
            if (LocalDate.parse(row.localDate) != expected || !row.qualifies()) break
            streak++
            expected = expected.minusDays(1)
        }
    }
    val inRange = history.take(range.days).flatMap { it.checklist }
    val pct = if (inRange.isEmpty()) null else (inRange.count { it.done } * 100.0 / inRange.size).roundToInt()
    return HabitLine(streak, pct)
}

fun habitText(h: HabitLine): String =
    if (h.pctDone == null) "Checklist: no items in this range"
    else "Checklist: ${h.streak}-day streak · ${h.pctDone}% done in this range"

// ---- driver cards ----

const val NO_DRIVERS = "No clear pattern yet — needs more days."

private const val MIN_GROUP = 5
private const val MIN_GAP = 5.0
private const val MAX_CARDS = 3

private fun median(xs: List<Double>): Double {
    val s = xs.sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
}

/**
 * Up to three "what moves your readiness" sentences, biggest difference first, from all fetched points (never the
 * range). A card needs ≥ 5 days in each group and group means ≥ 5 points apart.
 */
fun driverCards(points: List<TrendPoint>): List<String> {
    data class Card(val gap: Double, val text: String)

    fun pairs(f: (TrendPoint) -> Double?) = points.mapNotNull { p -> val v = f(p); if (v != null && p.readiness != null) v to p.readiness else null }

    fun card(a: List<Int>, b: List<Int>, text: (Int, Int) -> String): Card? {
        if (a.size < MIN_GROUP || b.size < MIN_GROUP) return null
        val ma = a.average()
        val mb = b.average()
        if (abs(ma - mb) < MIN_GAP) return null
        return Card(abs(ma - mb), text(ma.roundToInt(), mb.roundToInt()))
    }

    fun belowMedian(name: String, f: (TrendPoint) -> Double?): Card? {
        val ps = pairs(f)
        if (ps.isEmpty()) return null
        val med = median(ps.map { it.first })
        return card(ps.filter { it.first < med }.map { it.second }, ps.filter { it.first >= med }.map { it.second }) { below, rest ->
            "When $name is below your usual (${med.roundToInt()}), readiness averages $below vs $rest."
        }
    }

    val sleep = pairs { it.sleepH }.let { ps ->
        card(ps.filter { it.first >= 7 }.map { it.second }, ps.filter { it.first < 6 }.map { it.second }) { hi, lo ->
            "After 7h+ sleep your readiness averages $hi. Under 6h: $lo."
        }
    }
    val hrv = belowMedian("HRV") { it.hrv }
    val rhr = pairs { it.rhr }.takeIf { it.isNotEmpty() }?.let { ps ->
        val med = median(ps.map { it.first })
        card(ps.filter { it.first > med }.map { it.second }, ps.filter { it.first <= med }.map { it.second }) { above, rest ->
            "When resting HR is above your usual (${med.roundToInt()}), readiness averages $above vs $rest."
        }
    }
    val bb = belowMedian("Body Battery") { it.bodyBattery }

    return listOfNotNull(sleep, hrv, rhr, bb).sortedByDescending { it.gap }.take(MAX_CARDS).map { it.text }
}

// ---- readout ----

private val READOUT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun f0(v: Double) = String.format(Locale.ENGLISH, "%.0f", v)
private fun f1(v: Double) = String.format(Locale.ENGLISH, "%.1f", v)

/** The scrub readout for one day; null parts are left out. */
fun readout(p: TrendPoint): String {
    val parts = mutableListOf(READOUT_DATE.format(LocalDate.parse(p.date)))
    when {
        p.readiness != null -> parts += "Readiness ${p.readiness}" + (p.forecastForThisDay?.let { " (fcst $it)" } ?: "")
        p.forecastForThisDay != null -> parts += "fcst ${p.forecastForThisDay}"
    }
    p.hrv?.let { parts += "HRV ${f0(it)}" }
    p.sleepH?.let { parts += "Sleep ${f1(it)}h" }
    p.rhr?.let { parts += "RHR ${f0(it)}" }
    p.bodyBattery?.let { parts += "BB ${f0(it)}" }
    p.weightKg?.let { parts += "${f1(it)} kg" }
    p.bodyFatPct?.let { parts += "${f1(it)}%" }
    return parts.joinToString(" · ")
}
