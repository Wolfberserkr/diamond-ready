package com.wolfberserkr.huginn.core.sleep

import com.wolfberserkr.huginn.core.data.PlanRow
import java.time.Instant

/** The owner's switches in Sleep options. */
data class SleepPrefs(val countdown: Boolean = true, val dnd: Boolean = true, val grayscale: Boolean = true)

/** Order matters: alarms at the same moment run in this order (wind-down ends before sleep starts). */
enum class SleepAction { COUNTDOWN, WINDDOWN_ON, WINDDOWN_OFF, SLEEP_ON, SLEEP_OFF }

/**
 * One exact alarm. [id] depends only on the action and the kind of period, so a changed plan replaces an alarm
 * rather than adding one. [key] names the period ("sleep:2026-12-08", "nap:2026-12-07", "winddown:…",
 * "countdown:…"); the app records it in `started` when an ON action or the countdown fires.
 */
data class SleepAlarm(val id: Int, val action: SleepAction, val at: Instant, val key: String)

private const val ID_BASE = 41_000

private data class Period(val kind: String, val date: String, val start: Instant, val end: Instant, val on: SleepAction?, val off: SleepAction?, val idOn: Int, val idOff: Int) {
    val key get() = "$kind:$date"
}

/**
 * The alarms for the next sleep (countdown, wind-down mode, sleep mode) and the next nap (sleep mode), given the
 * owner's switches, the sleeps they skipped ("Not tonight", by plan date) and the periods that already started.
 *
 * - A period ahead gets its ON at its start and its OFF at its end.
 * - A period under way that never started (the phone was off, or the app was just installed) starts now; one that
 *   already started gets only its OFF, so a mode the owner switched off by hand stays off.
 * - A skipped sleep under way gets its OFF now; otherwise nothing.
 * - Past periods give nothing. Sorted by time, then action.
 */
fun sleepAlarms(plans: List<PlanRow>, now: Instant, prefs: SleepPrefs, skipped: Set<String>, started: Set<String>): List<SleepAlarm> {
    val periods = buildList {
        nextSleep(plans, now)?.let { s ->
            if (prefs.countdown) add(Period("countdown", s.date, s.windDown, s.bed, SleepAction.COUNTDOWN, null, ID_BASE + 1, 0))
            // With Do Not Disturb off, the wind-down mode carries grayscale through the sleep too.
            if (prefs.grayscale) add(Period("winddown", s.date, s.windDown, windDownEnd(s, prefs), SleepAction.WINDDOWN_ON, SleepAction.WINDDOWN_OFF, ID_BASE + 2, ID_BASE + 3))
            if (prefs.dnd) add(Period("sleep", s.date, s.bed, s.wake, SleepAction.SLEEP_ON, SleepAction.SLEEP_OFF, ID_BASE + 4, ID_BASE + 5))
        }
        if (prefs.dnd) nextNap(plans, now)?.let { n ->
            add(Period("nap", n.date, n.from, n.to, SleepAction.SLEEP_ON, SleepAction.SLEEP_OFF, ID_BASE + 6, ID_BASE + 7))
        }
    }
    val out = mutableListOf<SleepAlarm>()
    for (p in periods) {
        if (!p.end.isAfter(now)) continue
        val underWay = !p.start.isAfter(now)
        if (p.kind != "nap" && p.date in skipped) {
            if (underWay) p.off?.let { out += SleepAlarm(p.idOff, it, now, p.key) }
            continue
        }
        if (!underWay) {
            p.on?.let { out += SleepAlarm(p.idOn, it, p.start, p.key) }
        } else if (p.key !in started) {
            p.on?.let { out += SleepAlarm(p.idOn, it, now, p.key) }
        }
        p.off?.let { out += SleepAlarm(p.idOff, it, p.end, p.key) }
    }
    return out.sortedWith(compareBy<SleepAlarm>({ it.at }, { it.action.ordinal }))
}

/** Wind-down ends at lights out when the sleep mode takes over (and brings grayscale); otherwise at wake. */
private fun windDownEnd(s: Sleep, prefs: SleepPrefs): Instant = if (prefs.dnd) s.bed else s.wake

/** Huginn's two Android modes. */
enum class SleepMode { WINDDOWN, SLEEP }

/**
 * The modes with no period under way right now, which the app switches off at once. A mode whose period moved,
 * vanished or ended while the phone was off would otherwise stay on until its next scheduled OFF, which may belong
 * to a later period. A mode with a period under way is left as it is (the owner may have switched it off by hand).
 */
fun idleModes(plans: List<PlanRow>, now: Instant, prefs: SleepPrefs, skipped: Set<String>): Set<SleepMode> {
    fun underWay(start: Instant, end: Instant) = !start.isAfter(now) && end.isAfter(now)
    val sleep = nextSleep(plans, now)?.takeIf { it.date !in skipped }
    val nap = nextNap(plans, now)
    val windDownOn = prefs.grayscale && sleep != null && underWay(sleep.windDown, windDownEnd(sleep, prefs))
    val sleepOn = prefs.dnd && ((sleep != null && underWay(sleep.bed, sleep.wake)) || (nap != null && underWay(nap.from, nap.to)))
    return buildSet {
        if (!windDownOn) add(SleepMode.WINDDOWN)
        if (!sleepOn) add(SleepMode.SLEEP)
    }
}
