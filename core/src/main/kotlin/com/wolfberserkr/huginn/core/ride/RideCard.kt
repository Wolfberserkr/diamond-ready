package com.wolfberserkr.huginn.core.ride

import com.wolfberserkr.huginn.core.data.RideRow
import com.wolfberserkr.huginn.core.data.Snapshot
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Today ride card: a heading, its lines (conditions, then warnings still ahead), and when the forecast was fetched. */
data class RideCardText(val heading: String, val lines: List<String>, val footnote: String)

private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DAY_HM: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)
private val FRESH: Duration = Duration.ofHours(6)
private const val HEADWIND_KMH = 20

private fun instant(s: String?): Instant? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
private fun Instant.hm(zone: ZoneId) = HM.format(atZone(zone))

private class Window(val from: Instant, val to: Instant)
private fun RideRow.window(): Window? {
    val from = instant(rideFrom) ?: return null
    val to = instant(rideTo) ?: return null
    return Window(from, to)
}

/**
 * Today's row while its ride window hasn't ended; then tomorrow's; else today's (with what's left of its warnings).
 * Null when there is no row for today or tomorrow, or the row is unreadable.
 */
fun rideCard(snapshot: Snapshot, now: Instant, zone: ZoneId): RideCardText? {
    val rows = snapshot.ride.orEmpty().filter { instant(it.fetchedAt) != null }
    val todayDate = now.atZone(zone).toLocalDate()
    val today = rows.firstOrNull { it.localDate == todayDate.toString() }
    val tomorrow = rows.firstOrNull { it.localDate == todayDate.plusDays(1).toString() }
    val (row, label) = when {
        today != null && today.window()?.to?.isAfter(now) == true -> today to "today"
        tomorrow != null -> tomorrow to "tomorrow"
        today != null -> today to "today"
        else -> return null
    }
    val window = row.window()?.takeIf { it.to.isAfter(now) }
    val heading = when {
        window != null -> "Ride $label ${window.from.hm(zone)}–${window.to.hm(zone)}"
        row.window() != null -> "No ride window left $label"
        else -> "No ride window $label"
    }
    val lines = buildList {
        if (window != null) {
            val verdict = when (row.verdict) { "good" -> "Good"; "hard" -> "Hard"; else -> "OK" }
            add("$verdict · feels ${row.feelsMax ?: "?"}°, wind ${row.windKmh ?: "?"} km/h from ${row.windDir ?: "?"}")
            if ((row.windKmh ?: 0) >= HEADWIND_KMH) add("Start into the wind")
        }
        val uvFrom = instant(row.uvFrom)
        val uvTo = instant(row.uvTo)
        if (uvFrom != null && uvTo != null && uvTo.isAfter(now)) add("UV 8+ ${uvFrom.hm(zone)}–${uvTo.hm(zone)} (peak ${row.uvPeak ?: "?"})")
        val rainFrom = instant(row.rainFrom)
        val rainTo = instant(row.rainTo)
        if (rainFrom != null && rainTo != null && rainTo.isAfter(now)) add("Rain likely ${rainFrom.hm(zone)}–${rainTo.hm(zone)} (${row.rainPeak ?: "?"}%)")
    }
    return RideCardText(heading, lines, footnote(instant(row.fetchedAt)!!, now, zone))
}

/** "Forecast 05:07" while fresh (6 h); then "Forecast from 05:07", "from yesterday 21:07" or "from Fri 21:07". */
private fun footnote(fetched: Instant, now: Instant, zone: ZoneId): String {
    if (!Duration.between(fetched, now).minus(FRESH).isPositive) return "Forecast ${fetched.hm(zone)}"
    val day = fetched.atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    return when (day) {
        today -> "Forecast from ${fetched.hm(zone)}"
        today.minusDays(1) -> "Forecast from yesterday ${fetched.hm(zone)}"
        else -> "Forecast from ${DAY_HM.format(fetched.atZone(zone))}"
    }
}
