package com.wolfberserkr.huginn.core.sleep

import com.wolfberserkr.huginn.core.data.PlanRow
import com.wolfberserkr.huginn.core.sleep.SleepAction.COUNTDOWN
import com.wolfberserkr.huginn.core.sleep.SleepAction.SLEEP_OFF
import com.wolfberserkr.huginn.core.sleep.SleepAction.SLEEP_ON
import com.wolfberserkr.huginn.core.sleep.SleepAction.WINDDOWN_OFF
import com.wolfberserkr.huginn.core.sleep.SleepAction.WINDDOWN_ON
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SleepScheduleTest {
    private val zone = ZoneId.of("America/Aruba")
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()

    private val mon = PlanRow(
        localDate = "2026-12-07", shiftKind = "Night",
        wakeAt = "2026-12-07T15:30:00+00:00", bedAt = "2026-12-07T08:30:00+00:00",
        napFrom = "2026-12-07T20:30:00+00:00", napTo = "2026-12-07T22:00:00+00:00",
        windDownAt = "2026-12-07T07:45:00+00:00", caffeineBy = "2026-12-07T02:30:00+00:00",
    )
    private val tue = PlanRow(
        localDate = "2026-12-08", wakeAt = "2026-12-08T15:00:00+00:00", bedAt = "2026-12-08T10:00:00+00:00",
        windDownAt = "2026-12-08T09:15:00+00:00", caffeineBy = "2026-12-08T04:00:00+00:00",
    )
    private val plans = listOf(mon, tue)

    private fun alarms(
        now: String,
        prefs: SleepPrefs = SleepPrefs(),
        skipped: Set<String> = emptySet(),
        started: Set<String> = emptySet(),
        rows: List<PlanRow> = plans,
    ) = sleepAlarms(rows, at(now), prefs, skipped, started)

    /** (action, local time, key) triples, for readable assertions. */
    private fun List<SleepAlarm>.brief() = map { Triple(it.action, LocalDateTime.ofInstant(it.at, zone).toString(), it.key) }

    @Test fun mondaySchedule() {
        assertEquals(
            listOf(
                Triple(SLEEP_ON, "2026-12-07T16:30", "nap:2026-12-07"),
                Triple(SLEEP_OFF, "2026-12-07T18:00", "nap:2026-12-07"),
                Triple(COUNTDOWN, "2026-12-08T05:15", "countdown:2026-12-08"),
                Triple(WINDDOWN_ON, "2026-12-08T05:15", "winddown:2026-12-08"),
                Triple(WINDDOWN_OFF, "2026-12-08T06:00", "winddown:2026-12-08"),
                Triple(SLEEP_ON, "2026-12-08T06:00", "sleep:2026-12-08"),
                Triple(SLEEP_OFF, "2026-12-08T11:00", "sleep:2026-12-08"),
            ),
            alarms("2026-12-07T14:00").brief(),
        )
    }

    @Test fun insidePeriodStartsNow() {
        assertEquals(
            listOf(
                Triple(SLEEP_ON, "2026-12-08T06:30", "sleep:2026-12-08"),
                Triple(SLEEP_OFF, "2026-12-08T11:00", "sleep:2026-12-08"),
            ),
            alarms("2026-12-08T06:30").brief(),
        )
        // Mid-wind-down: the countdown and grayscale start now.
        assertEquals(
            listOf(COUNTDOWN, WINDDOWN_ON, WINDDOWN_OFF, SLEEP_ON, SLEEP_OFF),
            alarms("2026-12-08T05:30").map { it.action },
        )
        assertEquals(at("2026-12-08T05:30"), alarms("2026-12-08T05:30").first().at)
    }

    @Test fun manualOffStaysOff() {
        assertEquals(
            listOf(Triple(SLEEP_OFF, "2026-12-08T11:00", "sleep:2026-12-08")),
            alarms("2026-12-08T06:30", started = setOf("sleep:2026-12-08")).brief(),
        )
        // A countdown that already fired isn't posted again by a later refresh.
        assertEquals(
            listOf(WINDDOWN_OFF, SLEEP_ON, SLEEP_OFF),
            alarms("2026-12-08T05:30", started = setOf("countdown:2026-12-08", "winddown:2026-12-08")).map { it.action },
        )
    }

    @Test fun prefsGateActions() {
        val noDnd = alarms("2026-12-07T14:00", SleepPrefs(dnd = false)).map { it.action }
        assertEquals(listOf(COUNTDOWN, WINDDOWN_ON, WINDDOWN_OFF), noDnd)
        val noGray = alarms("2026-12-07T14:00", SleepPrefs(grayscale = false)).map { it.action }
        assertEquals(listOf(SLEEP_ON, SLEEP_OFF, COUNTDOWN, SLEEP_ON, SLEEP_OFF), noGray)
        val noCountdown = alarms("2026-12-07T14:00", SleepPrefs(countdown = false)).map { it.action }
        assertTrue(COUNTDOWN !in noCountdown)
    }

    @Test fun skipIsPerSleep() {
        // Skipping Tuesday's sleep leaves Monday's nap alone.
        assertEquals(
            listOf(SLEEP_ON to "nap:2026-12-07", SLEEP_OFF to "nap:2026-12-07"),
            alarms("2026-12-07T14:00", skipped = setOf("2026-12-08")).map { it.action to it.key },
        )
        // "Not tonight" pressed during wind-down switches the wind-down mode off now, and the sleep mode never starts.
        assertEquals(
            listOf(Triple(WINDDOWN_OFF, "2026-12-08T05:30", "winddown:2026-12-08")),
            alarms("2026-12-08T05:30", skipped = setOf("2026-12-08")).brief(),
        )
    }

    @Test fun scheduleIsDeterministic() {
        val a = alarms("2026-12-07T14:00")
        assertEquals(a, alarms("2026-12-07T14:00"))
        val later = alarms("2026-12-07T14:00", rows = listOf(mon, tue.copy(bedAt = "2026-12-08T11:00:00+00:00", windDownAt = "2026-12-08T10:15:00+00:00")))
        assertEquals(a.map { it.id }, later.map { it.id }) // a moved bedtime replaces the same alarms
        assertEquals(a.size, a.map { it.id }.toSet().size) // every alarm has its own id
    }

    @Test fun vanishedPeriodStops() {
        assertEquals(emptyList(), alarms("2026-12-07T14:00", rows = emptyList()))
        assertEquals(emptyList(), alarms("2026-12-09T14:00")) // everything is in the past
    }

    // ---- Which modes must be off now (review fix) ----
    private fun idle(now: String, prefs: SleepPrefs = SleepPrefs(), skipped: Set<String> = emptySet(), rows: List<PlanRow> = plans) =
        idleModes(rows, at(now), prefs, skipped)

    @Test fun vanishedNapWithLaterSleepStopsSleepMode() {
        // Mid-nap, the roster change removes the nap; tonight's sleep is still planned.
        assertEquals(setOf(SleepMode.WINDDOWN, SleepMode.SLEEP), idle("2026-12-07T17:00", rows = listOf(mon.copy(napFrom = null, napTo = null), tue)))
        assertEquals(setOf(SleepMode.WINDDOWN), idle("2026-12-07T17:00")) // with the nap, sleep mode stays as it is
    }

    @Test fun movedWakeStopsSleepMode() {
        // Asleep at 07:00; the plan's wake moves to 06:45, before now.
        val moved = tue.copy(wakeAt = "2026-12-08T10:45:00+00:00")
        assertEquals(setOf(SleepMode.WINDDOWN, SleepMode.SLEEP), idle("2026-12-08T07:00", rows = listOf(mon, moved)))
        assertEquals(setOf(SleepMode.WINDDOWN), idle("2026-12-08T07:00"))
    }

    @Test fun rebootAfterWakeStopsEverything() =
        assertEquals(setOf(SleepMode.WINDDOWN, SleepMode.SLEEP), idle("2026-12-08T12:00"))

    @Test fun windDownUnderWayKeepsWindDown() = assertEquals(setOf(SleepMode.SLEEP), idle("2026-12-08T05:30"))

    @Test fun switchOffOrSkipMakesModeIdle() {
        assertEquals(setOf(SleepMode.WINDDOWN, SleepMode.SLEEP), idle("2026-12-08T07:00", SleepPrefs(dnd = false, grayscale = false)))
        assertEquals(setOf(SleepMode.WINDDOWN, SleepMode.SLEEP), idle("2026-12-08T05:30", skipped = setOf("2026-12-08")))
    }

    @Test fun grayscaleLastsThroughSleepWithoutDnd() {
        // With Do Not Disturb off, the wind-down mode carries grayscale until wake.
        assertEquals(
            listOf(
                Triple(COUNTDOWN, "2026-12-08T05:15", "countdown:2026-12-08"),
                Triple(WINDDOWN_ON, "2026-12-08T05:15", "winddown:2026-12-08"),
                Triple(WINDDOWN_OFF, "2026-12-08T11:00", "winddown:2026-12-08"),
            ),
            alarms("2026-12-07T14:00", SleepPrefs(dnd = false)).brief().filter { "nap" !in it.third },
        )
        assertEquals(setOf(SleepMode.SLEEP), idle("2026-12-08T07:00", SleepPrefs(dnd = false)))
        // With Do Not Disturb on, wind-down still ends at lights out (the sleep mode carries grayscale).
        assertEquals(setOf(SleepMode.WINDDOWN), idle("2026-12-08T07:00"))
    }
}
