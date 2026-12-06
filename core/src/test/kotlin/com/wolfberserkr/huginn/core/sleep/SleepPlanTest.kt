package com.wolfberserkr.huginn.core.sleep

import com.wolfberserkr.huginn.core.data.PlanRow
import com.wolfberserkr.huginn.core.data.ShiftRow
import com.wolfberserkr.huginn.core.data.Snapshot
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Fixture: Sunday's double (13:00–03:30) into Monday 7 Dec's night shift (21:00–05:00), as Jarvis plans it. */
class SleepPlanTest {
    private val zone = ZoneId.of("America/Aruba")
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()

    private val mon = PlanRow(
        localDate = "2026-12-07", shiftKind = "Night",
        wakeAt = "2026-12-07T15:30:00+00:00", bedAt = "2026-12-07T08:30:00+00:00",
        napFrom = "2026-12-07T20:30:00+00:00", napTo = "2026-12-07T22:00:00+00:00",
        windDownAt = "2026-12-07T07:45:00+00:00", caffeineBy = "2026-12-07T02:30:00+00:00",
    )
    private val tue = PlanRow(
        localDate = "2026-12-08", shiftKind = null,
        wakeAt = "2026-12-08T15:00:00+00:00", bedAt = "2026-12-08T10:00:00+00:00",
        windDownAt = "2026-12-08T09:15:00+00:00", caffeineBy = "2026-12-08T04:00:00+00:00",
    )
    private val night = ShiftRow("2026-12-08T01:00:00+00:00", "2026-12-08T09:00:00+00:00", "Night")
    private val thursday = ShiftRow("2026-12-10T17:00:00+00:00", "2026-12-11T02:00:00+00:00", "Afternoon")

    private fun snap(plans: List<PlanRow>? = listOf(mon, tue), shifts: List<ShiftRow>? = listOf(night, thursday)) =
        Snapshot(null, emptyList(), emptyList(), 0L, plans = plans, shifts = shifts)

    private fun card(now: String, s: Snapshot = snap()) = planCard(s, at(now), zone)

    @Test fun mondayCard() {
        val c = card("2026-12-07T14:00")!!
        assertEquals("Night shift 21:00–05:00", c.heading)
        assertEquals(
            listOf(
                PlanLine("Nap", "16:30–18:00", LocalTime.of(18, 0)),
                PlanLine("Last caffeine", "00:00", null),
                PlanLine("Lights out", "06:00 · wake 11:00", LocalTime.of(11, 0)),
            ),
            c.lines,
        )
    }

    @Test fun napGoneAfterItEnds() {
        val c = card("2026-12-07T18:30")!!
        assertEquals(listOf("Last caffeine", "Lights out"), c.lines.map { it.label })
    }

    @Test fun caffeineGoneAfterCutoff() {
        val c = card("2026-12-08T00:30")!!
        assertEquals(listOf("Lights out"), c.lines.map { it.label })
    }

    @Test fun asleepStillShowsCurrentSleep() {
        val c = card("2026-12-08T07:00")!!
        assertEquals(PlanLine("Lights out", "06:00 · wake 11:00", LocalTime.of(11, 0)), c.lines.single())
        assertNull(c.heading) // the night shift has ended
    }

    @Test fun missingNewColumns() {
        val old = tue.copy(windDownAt = null, caffeineBy = null)
        val s = nextSleep(listOf(old), at("2026-12-07T19:00"))!!
        assertEquals(at("2026-12-08T05:15"), s.windDown) // bed 06:00 − 45 min
        assertNull(s.caffeineBy)
        assertEquals(listOf("Lights out"), card("2026-12-07T19:00", snap(listOf(old)))!!.lines.map { it.label })
    }

    @Test fun noPlansGivesNull() {
        assertNull(card("2026-12-07T14:00", snap(plans = null)))
        assertNull(card("2026-12-07T14:00", snap(plans = emptyList())))
        assertNull(card("2026-12-09T14:00")) // every plan is in the past
    }

    @Test fun alarmOnlyWithin24h() {
        val c = card("2026-12-07T09:00", snap(listOf(tue)))!! // wake Tue 11:00 is 26 h away
        assertNull(c.lines.single { it.label == "Lights out" }.alarm)
    }

    @Test fun nextNapIsTheEarliestUnfinished() {
        assertEquals(Nap("2026-12-07", at("2026-12-07T16:30"), at("2026-12-07T18:00")), nextNap(listOf(mon, tue), at("2026-12-07T17:00")))
        assertNull(nextNap(listOf(mon, tue), at("2026-12-07T18:00")))
    }

    @Test fun badTimestampsAreSkipped() {
        val broken = tue.copy(wakeAt = "soon")
        assertNull(nextSleep(listOf(broken), at("2026-12-07T19:00")))
    }

    @Test fun countdownCopy() {
        val s = nextSleep(listOf(mon, tue), at("2026-12-08T05:20"))!!
        assertEquals("Lights out at 06:00 · wake 11:00", countdownTitle(s, zone))
        assertEquals("Screens off, cool room. Last caffeine was 00:00.", countdownText(s, zone))
        assertEquals("Screens off, cool room.", countdownText(s.copy(caffeineBy = null), zone))
    }

    @Test fun shiftCountdown() {
        val s = nextShift(listOf(night, thursday), at("2026-12-07T17:40"))
        assertEquals("Next shift in 3h 20m" to "Night · 21:00–05:00", shiftWidgetText(s, at("2026-12-07T17:40"), zone))
        assertEquals("Next shift in 45m" to "Night · 21:00–05:00", shiftWidgetText(s, at("2026-12-07T20:15"), zone))
    }

    @Test fun shiftFarAway() {
        val s = nextShift(listOf(thursday), at("2026-12-05T16:00"))
        assertEquals("Next shift Thu 13:00" to "Afternoon · 13:00–22:00", shiftWidgetText(s, at("2026-12-05T16:00"), zone))
    }

    @Test fun shiftInProgress() {
        val now = at("2026-12-08T02:50")
        assertEquals("On shift · ends in 2h 10m" to "Night · 21:00–05:00", shiftWidgetText(nextShift(listOf(night, thursday), now), now, zone))
    }

    @Test fun noShifts() {
        assertEquals("No shifts in the next 2 weeks" to "", shiftWidgetText(null, at("2026-12-07T12:00"), zone))
        assertNull(nextShift(listOf(night), at("2026-12-08T05:00"))) // ended exactly now
    }

    @Test fun noEmoji() {
        val texts = buildList {
            listOf("2026-12-07T14:00", "2026-12-08T00:30", "2026-12-08T07:00").forEach { now ->
                card(now)?.let { c -> c.heading?.let(::add); c.lines.forEach { add(it.label); add(it.value) } }
            }
            val s = nextSleep(listOf(tue), at("2026-12-07T19:00"))!!
            add(countdownTitle(s, zone)); add(countdownText(s, zone))
            listOf("2026-12-05T16:00", "2026-12-07T17:40", "2026-12-08T02:50").forEach { now ->
                val (a, b) = shiftWidgetText(nextShift(listOf(night, thursday), at(now)), at(now), zone); add(a); add(b)
            }
            val (a, b) = shiftWidgetText(null, at("2026-12-07T12:00"), zone); add(a); add(b)
        }
        texts.forEach { t -> assertFalse(t.codePoints().anyMatch(::isEmoji), "emoji in: $t") }
    }

    // ---- Minor fixes ----
    @Test fun defaultShiftLabelIsNotDoubled() {
        val now = at("2026-12-07T14:00")
        for (kind in listOf("Shift", "", "  ")) {
            val c = card("2026-12-07T14:00", snap(shifts = listOf(night.copy(kind = kind))))!!
            assertEquals("Shift 21:00–05:00", c.heading)
            assertEquals("21:00–05:00", shiftWidgetText(nextShift(listOf(night.copy(kind = kind)), now), now, zone).second)
        }
        val named = listOf(night.copy(kind = "Night shift"))
        assertEquals("Night shift 21:00–05:00", card("2026-12-07T14:00", snap(shifts = named))!!.heading)
        assertEquals("Night · 21:00–05:00", shiftWidgetText(nextShift(named, now), now, zone).second)
    }

    @Test fun planWithoutWakeOrBedIsSkipped() {
        val now = at("2026-12-07T14:00")
        assertEquals("2026-12-08", nextSleep(listOf(mon.copy(wakeAt = null), tue), now)?.date)
        assertEquals("2026-12-08", nextSleep(listOf(mon.copy(bedAt = null), tue), now)?.date)
    }
}

/** Pictographs and dingbats: the emoji blocks, plus variation selector 16. */
internal fun isEmoji(cp: Int): Boolean = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp == 0xFE0F
