package com.wolfberserkr.huginn.core.widget

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.sleep.isEmoji
import com.wolfberserkr.huginn.core.ui.statCards
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsWidgetContentTest {
    private val rows = listOf(
        StatRow("ord", 60.0, 2), StatRow("str", 3900.0, 12, fading = true), StatRow("end", 2200.0, 9),
        StatRow("rec", 1000.0, 6), StatRow("dis", 500.0, 4), StatRow("phy", 300.0, 3), StatRow("all", 30000.0, 14),
    )
    private fun snap(stats: List<StatRow>) = Snapshot(today = null, stats = stats, history = emptyList(), fetchedAt = 0)

    @Test fun sixCellsInOrderWithOverall() {
        val c = statsWidgetContent(snap(rows), signedOut = false)
        assertEquals(listOf("STR", "END", "REC", "DIS", "PHY", "ORD"), c.cells.map { it.tag })
        assertEquals(listOf(12, 9, 6, 4, 3, 2), c.cells.map { it.level })
        assertEquals(statCards(rows).map { it.progress }, c.cells.map { it.progress })
        assertEquals(listOf(true, false, false, false, false, false), c.cells.map { it.fading })
        assertEquals(14, c.overall)
        assertTrue(c.hasData)
        assertEquals(
            "Huginn stats. Overall level 14. Strength 12 fading, Endurance 9, Recovery 6, Discipline 4, Physique 3, Order 2. Opens Stats.",
            c.description,
        )
    }

    @Test fun missingRowsAreSkipped() {
        val c = statsWidgetContent(snap(rows.filter { it.stat in setOf("str", "dis") }), signedOut = false)
        assertEquals(listOf("STR", "DIS"), c.cells.map { it.tag })
        assertNull(c.overall)
        assertEquals("Huginn stats. Strength 12 fading, Discipline 4. Opens Stats.", c.description)
    }

    @Test fun signedOutAndNoData() {
        assertEquals("Sign in to Huginn", statsWidgetContent(snap(rows), signedOut = true).description)
        assertTrue(statsWidgetContent(snap(rows), signedOut = true).signedOut)
        listOf(null, snap(emptyList()), snap(listOf(StatRow("all", 1.0, 1)))).forEach { s ->
            val c = statsWidgetContent(s, signedOut = false)
            assertFalse(c.hasData)
            assertEquals("Huginn stats. No data yet", c.description)
        }
    }

    @Test fun huginnWidgetSpokenHasNoEmoji() {
        val t = WidgetContent(72, Band.READY, 65, 14, emptyList(), true, signedOut = false, hasData = true).spoken()
        assertFalse(t.codePoints().anyMatch(::isEmoji), t)
    }

    @Test fun wideFrom250() {
        assertFalse(isWide(249))
        assertTrue(isWide(250))
    }

    @Test fun huginnWidgetSpoken() {
        val full = WidgetContent(72, Band.READY, 65, 14, emptyList(), false, signedOut = false, hasData = true)
        assertEquals("Readiness 72, ready. Tomorrow 65. Level 14. Opens Huginn.", full.spoken())
        assertEquals("Readiness 72, ready. Opens Huginn.", full.copy(forecast = null, level = null).spoken())
        assertEquals("Readiness waiting for sleep data. Opens Huginn.", full.copy(score = null, band = null, forecast = null, level = null).spoken())
        assertEquals("Readiness 72, ready. Tomorrow 65. Level 14. All done for today. Opens Huginn.", full.copy(allDone = true).spoken())
        assertEquals("Sign in to Huginn", full.copy(signedOut = true).spoken())
        assertEquals("No data yet", full.copy(hasData = false).spoken())
    }
}
