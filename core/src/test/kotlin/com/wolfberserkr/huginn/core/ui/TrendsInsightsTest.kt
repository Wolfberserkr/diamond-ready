package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayRow
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrendsInsightsTest {
    private fun pt(i: Int, r: Int? = null, f: Int? = null, hrv: Double? = null, sleep: Double? = null, rhr: Double? = null, bb: Double? = null) =
        TrendPoint(LocalDate.of(2026, 9, 1).plusDays(i.toLong()).toString(), r, f, hrv, sleep, rhr, bb)

    // ---- ranges ----
    @Test fun sliceShorterThanRangeReturnsAll() = assertEquals(5, List(5) { pt(it) }.inRange(TrendRange.D30).size)

    @Test fun sliceTakesNewest() {
        val pts = List(40) { pt(it) }
        assertEquals(pts.takeLast(7), pts.inRange(TrendRange.D7))
        assertEquals(30, pts.inRange(TrendRange.D30).size)
    }

    @Test fun ringsHiddenAt90() {
        assertTrue(TrendRange.D7.showRings)
        assertTrue(TrendRange.D30.showRings)
        assertFalse(TrendRange.D90.showRings)
    }

    // ---- hit rate ----
    @Test fun hitRateNeedsThreePairs() {
        val h = hitRate(listOf(pt(0, 50, 52), pt(1, 60, 61), pt(2, 70, null), pt(3, null, 40)))
        assertNull(h)
        assertEquals("Forecast: not enough days yet", hitRateText(h))
    }

    @Test fun hitRateMeanAndWithin5() {
        val h = hitRate(listOf(pt(0, 50, 52), pt(1, 60, 54), pt(2, 70, 80), pt(3, 40, 41)))!!
        assertEquals(HitRate(meanMiss = 5, within5Pct = 50, pairs = 4), h)
        assertEquals("Forecast: off by 5 on average · 50% within 5 points", hitRateText(h))
    }

    // ---- habit line ----
    private val today = LocalDate.of(2026, 12, 5)
    private fun items(done: Int, total: Int) = List(total) { ChecklistItem("i$it", "g", "l", it < done, false, true) }
    private fun hday(back: Int, done: Int, total: Int) = DayRow(today.minusDays(back.toLong()).toString(), checklist = items(done, total))

    @Test fun streakCountsBackFromYesterday() {
        val h = listOf(hday(0, 1, 2), hday(1, 5, 5), hday(2, 4, 5), hday(3, 3, 5))
        assertEquals(2, habitLine(h, TrendRange.D30).streak)
    }

    @Test fun todayJoinsStreakOnceQualified() {
        val h = listOf(hday(0, 2, 2), hday(1, 5, 5), hday(2, 4, 5), hday(3, 3, 5))
        assertEquals(3, habitLine(h, TrendRange.D30).streak)
    }

    @Test fun emptyChecklistBreaksStreak() {
        val h = listOf(hday(0, 0, 2), hday(1, 5, 5), hday(2, 0, 0), hday(3, 5, 5))
        assertEquals(1, habitLine(h, TrendRange.D30).streak)
    }

    @Test fun missingDayBreaksStreak() {
        val h = listOf(hday(0, 0, 2), hday(1, 5, 5), hday(3, 5, 5))
        assertEquals(1, habitLine(h, TrendRange.D30).streak)
    }

    @Test fun gapRightAfterTodayMeansNoStreak() {
        val h = listOf(hday(0, 0, 2), hday(2, 5, 5), hday(3, 5, 5))
        assertEquals(0, habitLine(h, TrendRange.D30).streak)
    }

    @Test fun pctDoneOverRange() {
        // Newest 7 rows: 10 of 12 items done; the 8th row (outside D7) would drag it down.
        val h = listOf(hday(0, 2, 2), hday(1, 2, 2), hday(2, 1, 2), hday(3, 2, 2), hday(4, 1, 2), hday(5, 2, 2), hday(6, 0, 0), hday(7, 0, 10))
        val line = habitLine(h, TrendRange.D7)
        assertEquals(83, line.pctDone)
        assertEquals("Checklist: 2-day streak · 83% done in this range", habitText(line))
    }

    @Test fun habitTextNoItems() {
        val line = habitLine(listOf(hday(0, 0, 0)), TrendRange.D7)
        assertNull(line.pctDone)
        assertEquals("Checklist: no items in this range", habitText(line))
    }

    // ---- driver cards ----
    private fun sleepDays(lo: Int, hi: Int, nLo: Int = 5, nHi: Int = 5) =
        List(nLo) { pt(it, r = lo, sleep = 5.5) } + List(nHi) { pt(100 + it, r = hi, sleep = 7.5) }

    @Test fun sleepCard() =
        assertEquals(listOf("After 7h+ sleep your readiness averages 70. Under 6h: 50."), driverCards(sleepDays(50, 70)))

    @Test fun noCardBelowFiveDays() = assertEquals(emptyList(), driverCards(sleepDays(50, 70, nLo = 4)))

    @Test fun noCardBelowFivePoints() = assertEquals(emptyList(), driverCards(sleepDays(50, 54)))

    @Test fun hrvCardUsesMedian() {
        // HRV 20..29: median 24.5 → shown 25 (rounded half up via roundToInt); below 20..24 readiness 50, rest 60.
        val pts = List(10) { pt(it, r = if (it < 5) 50 else 60, hrv = 20.0 + it) }
        assertEquals(listOf("When HRV is below your usual (25), readiness averages 50 vs 60."), driverCards(pts))
    }

    @Test fun maxThreeSortedByGap() {
        val pts = List(10) { i ->
            val low = i < 5
            pt(
                i,
                r = if (low) 40 else 80,
                hrv = if (low) 20.0 else 40.0,
                sleep = if (low) 5.0 else 8.0,
                rhr = if (low) 70.0 else 50.0,
                bb = if (low) 20.0 else 60.0,
            )
        }
        val cards = driverCards(pts)
        assertEquals(3, cards.size)
        // A larger sleep gap moves sleep first: add 5 short-sleep days with readiness 20.
        val more = pts + List(5) { pt(200 + it, r = 20, sleep = 5.0) }
        assertTrue(driverCards(more).first().startsWith("After 7h+ sleep"))
    }

    @Test fun noDriversCopy() = assertEquals("No clear pattern yet — needs more days.", NO_DRIVERS)

    // ---- readout ----
    @Test fun readoutSkipsNulls() =
        assertEquals("Tue 2 Dec · Readiness 58 · HRV 27", readout(TrendPoint("2025-12-02", 58, null, hrv = 27.2)))

    @Test fun readoutFull() = assertEquals(
        "Tue 2 Dec · Readiness 58 (fcst 61) · HRV 27 · Sleep 6.8h · RHR 62 · BB 54 · 97.1 kg · 24.3%",
        readout(TrendPoint("2025-12-02", 58, 61, 27.0, 6.8, 62.0, 54.0, 97.1, 24.3)),
    )
}
