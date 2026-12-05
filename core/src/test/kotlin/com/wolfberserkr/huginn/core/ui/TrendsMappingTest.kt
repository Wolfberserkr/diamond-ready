package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.DayMetrics
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Readiness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrendsMappingTest {
    private fun day(date: String, readiness: Int? = null, forecastFor: String? = null, forecast: Int = 0, metrics: DayMetrics? = null) =
        DayRow(
            date,
            readiness?.let { Readiness(it, "moderate") },
            forecastFor?.let { Forecast(it, forecast, "moderate") },
            emptyList(),
            metrics,
        )

    @Test fun pairsReadinessWithPreviousDaysForecast() {
        // History arrives newest first.
        val pts = trendPoints(listOf(day("2026-12-04", readiness = 41), day("2026-12-03", readiness = 70, forecastFor = "2026-12-04", forecast = 58)))
        assertEquals(listOf("2026-12-03", "2026-12-04"), pts.map { it.date })
        assertNull(pts[0].forecastForThisDay)
        assertEquals(41, pts[1].readiness)
        assertEquals(58, pts[1].forecastForThisDay)
    }

    @Test fun pairsByDateNotPositionAcrossAGap() {
        val pts = trendPoints(
            listOf(
                day("2026-12-04", readiness = 41),
                day("2026-12-02", readiness = 70, forecastFor = "2026-12-03", forecast = 60),
                day("2026-12-01", readiness = 65),
            ),
        )
        // 3 Dec has no row, so 4 Dec must not pick up the 2 Dec forecast.
        assertNull(pts.single { it.date == "2026-12-04" }.forecastForThisDay)
        assertNull(pts.single { it.date == "2026-12-02" }.forecastForThisDay)
    }

    @Test fun forecastFromAnyRowMatchesByForDate() {
        val pts = trendPoints(listOf(day("2026-12-04", readiness = 41), day("2026-12-01", readiness = 65, forecastFor = "2026-12-04", forecast = 50)))
        assertEquals(50, pts.single { it.date == "2026-12-04" }.forecastForThisDay)
    }

    @Test fun carriesMetricsAndNullsAreGaps() {
        val pts = trendPoints(
            listOf(
                day("2026-12-02", metrics = DayMetrics(hrv = 55.0, rhr = 50.0, sleepH = 7.5)),
                day("2026-12-01", metrics = DayMetrics(hrv = null, rhr = 52.0, sleepH = null)),
                day("2026-11-30"),
            ),
        )
        assertEquals(listOf(null, null, 55.0), pts.map { it.hrv })
        assertEquals(listOf(null, null, 7.5), pts.map { it.sleepH })
        assertEquals(listOf(null, 52.0, 50.0), pts.map { it.rhr })
        assertNull(pts[0].readiness)
    }

    @Test fun emptyHistory() = assertEquals(emptyList(), trendPoints(emptyList()))
}
