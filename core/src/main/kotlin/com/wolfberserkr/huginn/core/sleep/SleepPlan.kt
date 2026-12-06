package com.wolfberserkr.huginn.core.sleep

import com.wolfberserkr.huginn.core.data.PlanRow
import com.wolfberserkr.huginn.core.data.ShiftRow
import com.wolfberserkr.huginn.core.data.Snapshot
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The sleep that ends on [date]: wind-down, lights out, wake, and the last caffeine before it (null if not planned). */
data class Sleep(val date: String, val windDown: Instant, val bed: Instant, val wake: Instant, val caffeineBy: Instant?)

data class Nap(val date: String, val from: Instant, val to: Instant)

data class Shift(val start: Instant, val end: Instant, val kind: String)

/** One row of the plan card. [alarm] is the clock time a one-tap alarm would set, when it is within 24 h. */
data class PlanLine(val label: String, val value: String, val alarm: LocalTime?)

data class PlanCard(val heading: String?, val lines: List<PlanLine>)

/** Used when a plan row predates the server storing wind-down times (Jarvis's default). */
private val DEFAULT_WIND_DOWN: Duration = Duration.ofMinutes(45)
private val ALARM_HORIZON: Duration = Duration.ofHours(24)
private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DAY_HM: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)

/** ISO instant with any offset ("…Z" or "…+00:00"); null when missing or malformed. */
private fun instant(s: String?): Instant? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

private fun PlanRow.toSleep(): Sleep? {
    val bed = instant(bedAt) ?: return null
    val wake = instant(wakeAt) ?: return null
    return Sleep(localDate, instant(windDownAt) ?: bed.minus(DEFAULT_WIND_DOWN), bed, wake, instant(caffeineBy))
}

/** The earliest planned sleep that hasn't ended yet (it may already have started). */
fun nextSleep(plans: List<PlanRow>, now: Instant): Sleep? =
    plans.mapNotNull { it.toSleep() }.filter { it.wake.isAfter(now) }.minByOrNull { it.wake }

/** The earliest planned nap that hasn't ended yet. */
fun nextNap(plans: List<PlanRow>, now: Instant): Nap? =
    plans.mapNotNull { p ->
        val from = instant(p.napFrom) ?: return@mapNotNull null
        val to = instant(p.napTo) ?: return@mapNotNull null
        Nap(p.localDate, from, to)
    }.filter { it.to.isAfter(now) }.minByOrNull { it.from }

/** The earliest shift that hasn't ended: the one in progress, or the next one. */
fun nextShift(shifts: List<ShiftRow>, now: Instant): Shift? =
    shifts.mapNotNull { s ->
        val start = instant(s.startsAt) ?: return@mapNotNull null
        val end = instant(s.endsAt) ?: return@mapNotNull null
        Shift(start, end, s.kind)
    }.filter { it.end.isAfter(now) }.minByOrNull { it.start }

private fun Instant.hm(zone: ZoneId) = HM.format(atZone(zone))

private fun alarmAt(t: Instant, now: Instant, zone: ZoneId): LocalTime? =
    if (t.isAfter(now) && !t.isAfter(now.plus(ALARM_HORIZON))) t.atZone(zone).toLocalTime().withSecond(0).withNano(0) else null

private fun shiftSpan(s: Shift, zone: ZoneId) = "${s.start.hm(zone)}–${s.end.hm(zone)}"

/** The roster label without a trailing "shift" ("Night shift" → "Night"); null when nothing is left (Jarvis's default "Shift"). */
private fun shiftName(kind: String): String? =
    kind.trim().replace(Regex("\\s*shift$", RegexOption.IGNORE_CASE), "").trim().ifEmpty { null }

/**
 * The Today card: the shift before the next sleep (if any), then the nap, last caffeine and lights out, each shown
 * only while it is still ahead (lights out stays until wake). Null when there is no plan to show.
 */
fun planCard(snapshot: Snapshot, now: Instant, zone: ZoneId): PlanCard? {
    val plans = snapshot.plans.orEmpty()
    val sleep = nextSleep(plans, now)
    val nap = nextNap(plans, now)
    if (sleep == null && nap == null) return null
    val shift = nextShift(snapshot.shifts.orEmpty(), now)?.takeIf { sleep == null || it.start.isBefore(sleep.bed) }
    val lines = buildList {
        if (nap != null && (sleep == null || nap.to.isBefore(sleep.wake))) {
            add(PlanLine("Nap", "${nap.from.hm(zone)}–${nap.to.hm(zone)}", alarmAt(nap.to, now, zone)))
        }
        if (sleep != null) {
            sleep.caffeineBy?.takeIf { it.isAfter(now) }?.let { add(PlanLine("Last caffeine", it.hm(zone), null)) }
            add(PlanLine("Lights out", "${sleep.bed.hm(zone)} · wake ${sleep.wake.hm(zone)}", alarmAt(sleep.wake, now, zone)))
        }
    }
    return PlanCard(shift?.let { (shiftName(it.kind)?.let { n -> "$n shift" } ?: "Shift") + " " + shiftSpan(it, zone) }, lines)
}

fun countdownTitle(s: Sleep, zone: ZoneId): String = "Lights out at ${s.bed.hm(zone)} · wake ${s.wake.hm(zone)}"

fun countdownText(s: Sleep, zone: ZoneId): String =
    "Screens off, cool room." + (s.caffeineBy?.let { " Last caffeine was ${it.hm(zone)}." } ?: "")

/** "3h 20m", or "45m" under an hour; minutes rounded down. */
private fun span(d: Duration): String {
    val m = d.toMinutes().coerceAtLeast(0)
    return if (m < 60) "${m}m" else "${m / 60}h ${m % 60}m"
}

/** The next-shift widget's two lines. */
fun shiftWidgetText(shift: Shift?, now: Instant, zone: ZoneId): Pair<String, String> {
    if (shift == null) return "No shifts in the next 2 weeks" to ""
    val detail = shiftName(shift.kind)?.let { "$it · ${shiftSpan(shift, zone)}" } ?: shiftSpan(shift, zone)
    val first = when {
        !shift.start.isAfter(now) -> "On shift · ends in ${span(Duration.between(now, shift.end))}"
        Duration.between(now, shift.start) <= ALARM_HORIZON -> "Next shift in ${span(Duration.between(now, shift.start))}"
        else -> "Next shift ${DAY_HM.format(shift.start.atZone(zone))}"
    }
    return first to detail
}
