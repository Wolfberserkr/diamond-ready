package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Readiness
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.widget.WidgetSize
import com.wolfberserkr.huginn.core.widget.spoken
import com.wolfberserkr.huginn.core.widget.widgetContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaitingTest {
    // The new day starts at wake; its readiness waits for the sleep sync. Yesterday's row forecast today.
    private val yesterday = DayRow("2026-12-06", Readiness(59, "moderate"), Forecast("2026-12-07", 56, "moderate"))
    private val waiting = DayRow("2026-12-07", null, null)
    private fun snap(today: DayRow, vararg older: DayRow) = Snapshot(today, emptyList(), listOf(today) + older, 0L)

    @Test fun expectedIsYesterdaysForecastForToday() {
        assertEquals(Forecast("2026-12-07", 56, "moderate"), expectedToday(snap(waiting, yesterday)))
        assertNull(expectedToday(snap(waiting))) // no forecast made for today
        assertNull(expectedToday(snap(yesterday.copy(localDate = "2026-12-07", forecast = null), yesterday))) // readiness is in
        assertNull(expectedToday(null))
    }

    @Test fun waitingLinesOnToday() {
        assertEquals(
            listOf("Waiting for last night's sleep data.", "Expected today: 56, moderate (yesterday's forecast)."),
            waitingLines(snap(waiting, yesterday)),
        )
        assertEquals(listOf("Waiting for last night's sleep data."), waitingLines(snap(waiting)))
        assertEquals(emptyList(), waitingLines(snap(yesterday)))
    }

    @Test fun widgetShowsTheExpectedScoreWhileWaiting() {
        val c = widgetContent(WidgetSize.MEDIUM, snap(waiting, yesterday), signedOut = false)
        assertNull(c.score)
        assertEquals(56, c.expected)
        assertEquals("56", c.scoreText)
        assertEquals("EXPECTED", c.bandLabel)
        assertEquals("Readiness waiting for sleep data, expected 56. Opens Huginn.", c.copy(forecast = null, level = null).spoken())
        val none = widgetContent(WidgetSize.SMALL, snap(waiting), signedOut = false)
        assertEquals("--", none.scoreText)
        assertEquals("WAITING", none.bandLabel)
        val ready = widgetContent(WidgetSize.SMALL, snap(yesterday), signedOut = false)
        assertNull(ready.expected)
        assertEquals(Band.MODERATE, ready.band)
    }
}
