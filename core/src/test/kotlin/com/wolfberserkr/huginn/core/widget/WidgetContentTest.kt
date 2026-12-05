package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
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
        val c = widgetContent(WidgetSize.LARGE, null, signedOut = true)
        assertTrue(c.signedOut)
        assertNull(c.score)
        assertNull(c.band)
        assertTrue(c.checklist.isEmpty())
    }

    @Test fun noSnapshotHasNoData() {
        assertFalse(widgetContent(WidgetSize.LARGE, null, signedOut = false).hasData)
    }

    @Test fun nullReadinessShowsDashesAndKeepsLevelAndChecklist() {
        // Every morning until Jarvis syncs sleep data the server's day has readiness (and forecast) null.
        val d = day().copy(readiness = null, forecast = null)
        val c = widgetContent(WidgetSize.LARGE, snap(d), false)
        assertTrue(c.hasData)
        assertEquals("--", c.scoreText)
        assertEquals("WAITING", c.bandLabel)
        assertEquals("--", c.forecastText)
        assertEquals(14, c.level)
        assertTrue(c.checklist.isNotEmpty())
    }

    @Test fun smallIsScoreAndBandOnly() {
        val c = widgetContent(WidgetSize.SMALL, snap(), false)
        assertEquals(82, c.score)
        assertEquals(Band.READY, c.band)
        assertNull(c.forecast)
        assertNull(c.level)
        assertTrue(c.checklist.isEmpty())
    }

    @Test fun bandIsServersNotRecomputed() {
        val d = day().let { it.copy(readiness = it.readiness!!.copy(score = 90, band = "low")) }
        assertEquals(Band.LOW, widgetContent(WidgetSize.SMALL, snap(d), false).band)
    }

    @Test fun mediumIsScoreForecastLevelNoChecklist() {
        val c = widgetContent(WidgetSize.MEDIUM, snap(), false)
        assertEquals(82, c.score)
        assertEquals(48, c.forecast)
        assertEquals(14, c.level)
        assertTrue(c.checklist.isEmpty())
    }

    @Test fun largeListsOnlyUnfinishedMaxFour() {
        val d = day().copy(checklist = listOf(
            item("1", true), item("2", false), item("3", true), item("4", false),
            item("5", false), item("6", true), item("7", false), item("8", false),
        ))
        val c = widgetContent(WidgetSize.LARGE, snap(d), false)
        assertEquals(listOf("2", "4", "5", "7"), c.checklist.map { it.id })
        assertFalse(c.allDone)
    }

    @Test fun largeAllDoneWhenEveryItemTicked() {
        val d = day().copy(checklist = listOf(item("1", true), item("2", true)))
        val c = widgetContent(WidgetSize.LARGE, snap(d), false)
        assertTrue(c.checklist.isEmpty())
        assertTrue(c.allDone)
    }

    @Test fun largeEmptyChecklistIsNotAllDone() {
        val c = widgetContent(WidgetSize.LARGE, snap(day().copy(checklist = emptyList())), false)
        assertFalse(c.allDone)
    }

    @Test fun scoreProgressIsClampedFraction() {
        fun p(score: Int) = widgetContent(WidgetSize.SMALL, snap(day().let { it.copy(readiness = it.readiness!!.copy(score = score)) }), false).scoreProgress
        assertEquals(0.35f, p(35))
        assertEquals(1f, p(130))
        assertEquals(0f, p(-5))
        assertEquals(0f, widgetContent(WidgetSize.SMALL, snap(day().copy(readiness = null)), false).scoreProgress)
    }
}
