package com.wolfberserkr.huginn.core.a11y

import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.core.sleep.isEmoji
import com.wolfberserkr.huginn.core.ui.StatCard
import com.wolfberserkr.huginn.core.ui.TrendRange
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.widget.statsWidgetContent
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SpokenTest {
    private val str = StatCard("str", "Strength", 12, 0.4f, fading = true, eta = "2026-12-13")
    private val end = StatCard("end", "Endurance", 9, 0.0f, fading = false, eta = null)

    @Test fun dial() {
        assertEquals("Readiness 72 of 100, ready", dialSpoken(Readiness(72, "ready")))
        assertEquals("Readiness 40 of 100, low, calibrating", dialSpoken(Readiness(40, "low", calibrating = true)))
        assertEquals("Readiness 60 of 100, moderate", dialSpoken(Readiness(60, "?")))
    }

    @Test fun forecastCard() {
        assertEquals("Tomorrow 65 of 100, moderate", forecastSpoken(Forecast("2026-12-09", 65, "moderate")))
        assertEquals("Tomorrow 80 of 100, ready", forecastSpoken(Forecast("2026-12-09", 80, "?")))
    }

    @Test fun statCards() {
        assertEquals("Strength, level 12, 40 percent to level 13, fading, next level about 13 December", statSpoken(str))
        assertEquals("Endurance, level 9, 0 percent to level 10", statSpoken(end))
        assertEquals("Strength, level 12, 40 percent to level 13", statSpoken(str.copy(fading = false, eta = "nonsense")))
        assertEquals("Overall level 14, 67 percent to level 15", overallSpoken(StatCard("all", "LVL", 14, 0.666f, false, null)))
        assertEquals("Stat shape: Strength 12, Endurance 9", hexagonSpoken(listOf(str, end)))
        assertEquals("Stat shape: no stats yet", hexagonSpoken(emptyList()))
    }

    @Test fun series() {
        assertEquals("HRV, last 30 days: latest 58, lowest 49, highest 66",
            seriesSpoken("HRV", TrendRange.D30, listOf(49.2, null, 66.0, 58.4, null), "%.0f", "No data in this range"))
        assertEquals("Weight in kilos, last 7 days: No weigh-ins in this range",
            seriesSpoken("Weight in kilos", TrendRange.D7, listOf(null, null), "%.1f", "No weigh-ins in this range"))
        assertEquals("Sleep in hours, last 90 days: latest 7.5, lowest 7.5, highest 7.5",
            seriesSpoken("Sleep in hours", TrendRange.D90, listOf(7.5), "%.1f", ""))
    }

    @Test fun seriesUsesTheScreensLocale() {
        assertEquals("Sleep in hours, last 30 days: latest 7,5, lowest 6,2, highest 7,5",
            seriesSpoken("Sleep in hours", TrendRange.D30, listOf(6.2, 7.5), "%.1f", "", Locale.forLanguageTag("nl")))
        assertEquals("Sleep in hours, last 30 days: latest 7.5, lowest 6.2, highest 7.5",
            seriesSpoken("Sleep in hours", TrendRange.D30, listOf(6.2, 7.5), "%.1f", "", Locale.US))
    }

    @Test fun readinessChart() {
        assertEquals("Readiness, last 30 days: average 68, latest 72, lowest 51, highest 85",
            readinessChartSpoken(TrendRange.D30, listOf(51, null, 85, 64, 72)))
        assertEquals("Readiness, last 7 days: no data", readinessChartSpoken(TrendRange.D7, listOf(null)))
    }

    @Test fun checkStates() {
        assertEquals("done", checkState(done = true, pending = false))
        assertEquals("not done", checkState(done = false, pending = false))
        assertEquals("saving", checkState(done = false, pending = true))
    }

    @Test fun shiftWidget() {
        assertEquals("Next shift in 3 hours 20 minutes. Night, 21:00 to 05:00. Opens Huginn.",
            shiftSpoken("Next shift in 3h 20m", "Night \u00b7 21:00\u201305:00"))
        assertEquals("On shift, ends in 1 hour 1 minute. 06:00 to 14:00. Opens Huginn.",
            shiftSpoken("On shift \u00b7 ends in 1h 1m", "06:00\u201314:00"))
        assertEquals("Next shift in 45 minutes. Opens Huginn.", shiftSpoken("Next shift in 45m", ""))
        assertEquals("No shifts in the next 2 weeks. Opens Huginn.", shiftSpoken("No shifts in the next 2 weeks", ""))
    }

    @Test fun noEmoji() {
        listOf(
            dialSpoken(Readiness(72, "ready", calibrating = true)), statSpoken(str), hexagonSpoken(listOf(str, end)),
            seriesSpoken("HRV", TrendRange.D30, listOf(1.0), "%.0f", ""), readinessChartSpoken(TrendRange.D30, listOf(1)),
            shiftSpoken("Next shift in 3h 20m", "Night \u00b7 21:00\u201305:00"),
            statsWidgetContent(Snapshot(null, listOf(StatRow("str", 1.0, 2, fading = true), StatRow("all", 1.0, 2)), emptyList(), 0), false).description,
        ).forEach { t -> assertFalse(t.codePoints().anyMatch(::isEmoji), t) }
    }
}
