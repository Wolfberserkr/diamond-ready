package com.wolfberserkr.huginn.core.ride

import com.wolfberserkr.huginn.core.data.RideRow
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.sleep.isEmoji
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class RideCardTest {
    private val zone = ZoneId.of("America/Aruba")
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()
    private fun iso(local: String) = at(local).toString()

    private val mon = RideRow(
        localDate = "2026-12-07", rideFrom = iso("2026-12-07T07:00"), rideTo = iso("2026-12-07T08:30"), rideMinutes = 90, rideCode = "E1",
        verdict = "good", feelsMax = 29, windKmh = 24, gustKmh = 36, windDir = "E", uvMax = 3, rainPct = 0,
        uvFrom = iso("2026-12-07T10:00"), uvTo = iso("2026-12-07T15:00"), uvPeak = 11,
        rainFrom = iso("2026-12-07T15:00"), rainTo = iso("2026-12-07T17:00"), rainPeak = 70, fetchedAt = iso("2026-12-07T05:07"),
    )
    private val tue = mon.copy(
        localDate = "2026-12-08", rideFrom = iso("2026-12-08T07:30"), rideTo = iso("2026-12-08T09:00"), verdict = "ok", feelsMax = 31, windKmh = 18,
        uvFrom = iso("2026-12-08T10:00"), uvTo = iso("2026-12-08T14:00"), uvPeak = 10, rainFrom = null, rainTo = null, rainPeak = null,
    )
    private fun snap(vararg rows: RideRow) = Snapshot(today = null, stats = emptyList(), history = emptyList(), fetchedAt = 0, ride = rows.toList())
    private fun card(now: String, s: Snapshot = snap(mon, tue)) = rideCard(s, at(now), zone)

    @Test fun todayBeforeItsWindowEnds() {
        val c = card("2026-12-07T06:00")!!
        assertEquals("Ride today 07:00–08:30", c.heading)
        assertEquals(
            listOf("Good · feels 29°, wind 24 km/h from E", "Start into the wind", "UV 8+ 10:00–15:00 (peak 11)", "Rain likely 15:00–17:00 (70%)"),
            c.lines,
        )
        assertEquals("Forecast 05:07", c.footnote)
        assertEquals("Ride today 07:00–08:30", card("2026-12-07T08:00")!!.heading) // under way
    }

    @Test fun tomorrowOnceTodaysWindowEnds() {
        val c = card("2026-12-07T08:30")!!
        assertEquals("Ride tomorrow 07:30–09:00", c.heading)
        assertEquals(listOf("OK · feels 31°, wind 18 km/h from E", "UV 8+ 10:00–14:00 (peak 10)"), c.lines)
    }

    @Test fun noWindowStillWarns() {
        val none = mon.copy(rideFrom = null, rideTo = null, verdict = null, feelsMax = null, windKmh = null, windDir = null)
        val c = card("2026-12-07T06:00", snap(none))!!
        assertEquals("No ride window today", c.heading)
        assertEquals(listOf("UV 8+ 10:00–15:00 (peak 11)", "Rain likely 15:00–17:00 (70%)"), c.lines)
        // Tomorrow's row wins over a today with no window.
        assertEquals("Ride tomorrow 07:30–09:00", card("2026-12-07T06:00", snap(none, tue))!!.heading)
        assertEquals("No ride window tomorrow", card("2026-12-07T09:00", snap(mon, tue.copy(rideFrom = null, rideTo = null)))!!.heading)
    }

    @Test fun pastWarningsDrop() {
        // Only today's row, its window over: say so, and keep only warnings still ahead.
        val c = card("2026-12-07T16:00", snap(mon))!!
        assertEquals("No ride window left today", c.heading)
        assertEquals(listOf("Rain likely 15:00–17:00 (70%)"), c.lines)
    }

    @Test fun staleForecastSaysWhen() {
        assertEquals("Forecast 05:07", card("2026-12-07T11:07")!!.footnote)
        assertEquals("Forecast from 05:07", card("2026-12-07T11:08", snap(mon.copy(rideTo = iso("2026-12-07T20:00"))))!!.footnote)
        val old = mon.copy(fetchedAt = iso("2026-12-06T21:07"))
        assertEquals("Forecast from yesterday 21:07", card("2026-12-07T06:00", snap(old))!!.footnote)
        assertEquals("Forecast from Fri 21:07", card("2026-12-07T06:00", snap(old.copy(fetchedAt = iso("2026-12-04T21:07"))))!!.footnote)
    }

    @Test fun nothingToShow() {
        assertNull(card("2026-12-07T06:00", Snapshot(null, emptyList(), emptyList(), 0)))
        assertNull(card("2026-12-07T06:00", snap()))
        assertNull(card("2026-12-10T06:00")) // rows are for other days
        assertNull(card("2026-12-07T06:00", snap(mon.copy(fetchedAt = "garbage", rideFrom = "bad"))))
    }

    @Test fun noEmoji() {
        val texts = listOf("2026-12-07T06:00", "2026-12-07T08:30", "2026-12-07T16:00").flatMap { now ->
            card(now)?.let { listOf(it.heading, it.footnote) + it.lines }.orEmpty()
        }
        texts.forEach { t -> assertFalse(t.codePoints().anyMatch(::isEmoji), "emoji in: $t") }
    }
}
