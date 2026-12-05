package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayMetrics
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.HuginnJson
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetContentTest {
    private fun day(): DayRow {
        val text = javaClass.getResourceAsStream("/huginn_day.json")!!.bufferedReader().readText()
        return HuginnJson.decodeFromString(DayRow.serializer(), text)
    }

    private val stats = listOf(
        StatRow("all", 1000.0, 14), StatRow("ord", 0.0, 11), StatRow("str", 0.0, 18), StatRow("end", 0.0, 12),
        StatRow("rec", 0.0, 9), StatRow("dis", 0.0, 21), StatRow("phy", 0.0, 7),
    )

    private fun snap(d: DayRow = day()) = Snapshot(d, stats, listOf(d), 0L)

    private fun item(id: String, done: Boolean, group: String = "tasks") = ChecklistItem(id, group, id, done, false, true)

    @Test fun sizeThresholds() {
        assertEquals(WidgetSize.SMALL, sizeFor(110, 110))
        assertEquals(WidgetSize.MEDIUM, sizeFor(250, 110))
        assertEquals(WidgetSize.LARGE, sizeFor(250, 250))
        assertEquals(WidgetSize.LARGE, sizeFor(100, 220))
        assertEquals(WidgetSize.MEDIUM, sizeFor(220, 219))
        assertEquals(WidgetSize.SMALL, sizeFor(219, 219))
    }

    @Test fun signedOutWithoutSnapshot() {
        val c = widgetContent(WidgetSize.LARGE, null, signedOut = true, asOf = null)
        assertTrue(c.signedOut)
        assertNull(c.score)
        assertNull(c.band)
        assertTrue(c.checklist.isEmpty())
    }

    @Test fun noSnapshotHasNoData() {
        val c = widgetContent(WidgetSize.LARGE, null, signedOut = false, asOf = null)
        assertFalse(c.hasData)
    }

    @Test fun nullReadinessStillShowsLevelStatsAndChecklist() {
        // Every morning until Jarvis syncs sleep data the server's day has readiness (and forecast) null.
        val d = day().copy(readiness = null, forecast = null)
        val c = widgetContent(WidgetSize.LARGE, snap(d), false, "as of 06:10")
        assertTrue(c.hasData)
        assertNull(c.score)
        assertEquals("--", c.scoreText)
        assertNull(c.band)
        assertEquals("WAITING", c.bandLabel)
        assertEquals(14, c.level)
        assertEquals("STR 18 END 12 REC 9 DIS 21 PHY 7 ORD 11", c.stats)
        assertTrue(c.checklist.isNotEmpty())
        assertEquals("as of 06:10", c.asOf)
    }

    @Test fun smallHasScoreBandLevelOnly() {
        val c = widgetContent(WidgetSize.SMALL, snap(), false, "as of 22:10")
        assertEquals(82, c.score)
        assertEquals("82", c.scoreText)
        assertEquals(Band.READY, c.band)
        assertEquals("READY", c.bandLabel)
        assertTrue(c.hasData)
        assertEquals(14, c.level)
        assertTrue(c.checklist.isEmpty())
        assertNull(c.stats)
        assertNull(c.metrics)
        assertNull(c.forecast)
        assertNull(c.next)
    }

    @Test fun bandIsServersNotRecomputed() {
        val d = day().let { it.copy(readiness = it.readiness!!.copy(score = 90, band = "low")) }
        assertEquals(Band.LOW, widgetContent(WidgetSize.SMALL, snap(d), false, null).band)
    }

    @Test fun mediumHasForecastMetricsStatsNext() {
        val c = widgetContent(WidgetSize.MEDIUM, snap(), false, "as of 22:10")
        assertEquals(48, c.forecast)
        assertEquals("HRV 64 · Sleep 7h48 · BB 88", c.metrics)
        assertEquals("STR 18 END 12 REC 9 DIS 21 PHY 7 ORD 11", c.stats)
        assertEquals("Strength A", c.next)
        assertTrue(c.checklist.isEmpty())
        assertEquals("as of 22:10", c.asOf)
    }

    @Test fun nextSkipsFinishedTraining() {
        val d = day().copy(checklist = listOf(item("a", true, "training"), item("b", false, "training")))
        assertEquals("b", widgetContent(WidgetSize.MEDIUM, snap(d), false, null).next)
    }

    @Test fun largeListsUnfinishedFirstMaxSix() {
        val d = day().copy(checklist = listOf(
            item("1", true), item("2", false), item("3", true), item("4", false),
            item("5", false), item("6", true), item("7", false), item("8", false),
        ))
        val ids = widgetContent(WidgetSize.LARGE, snap(d), false, null).checklist.map { it.id }
        assertEquals(listOf("2", "4", "5", "7", "8", "1"), ids)
    }

    @Test fun largeFixtureUnfinishedBeforeFinished() {
        val list = widgetContent(WidgetSize.LARGE, snap(), false, null).checklist
        assertEquals(listOf(false, false, false, true), list.map { it.done })
    }

    @Test fun metricsSleepCarriesToNextHour() {
        fun m(sleep: Double) = widgetContent(WidgetSize.MEDIUM, snap(day().copy(metrics = DayMetrics(sleepH = sleep))), false, null).metrics
        assertEquals("Sleep 7h00", m(6.999))
        assertEquals("Sleep 6h19", m(6.32))
        assertEquals("Sleep 6h05", m(6.0 + 5.0 / 60))
    }

    @Test fun metricsOmitsMissingAndRoundsDoubles() {
        val d = day().copy(metrics = DayMetrics(hrv = 25.6, bodyBattery = 77.5))
        assertEquals("HRV 26 · BB 78", widgetContent(WidgetSize.MEDIUM, snap(d), false, null).metrics)
    }

    @Test fun metricsNullWhenAllMissing() {
        assertNull(widgetContent(WidgetSize.MEDIUM, snap(day().copy(metrics = DayMetrics(rhr = 50.0))), false, null).metrics)
        assertNull(widgetContent(WidgetSize.MEDIUM, snap(day().copy(metrics = null)), false, null).metrics)
    }
}
