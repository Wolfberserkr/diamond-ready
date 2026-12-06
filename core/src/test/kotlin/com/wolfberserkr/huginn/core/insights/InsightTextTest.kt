package com.wolfberserkr.huginn.core.insights

import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.InsightHeat
import com.wolfberserkr.huginn.core.data.InsightIllness
import com.wolfberserkr.huginn.core.data.InsightPattern
import com.wolfberserkr.huginn.core.data.InsightSign
import com.wolfberserkr.huginn.core.data.InsightsData
import com.wolfberserkr.huginn.core.data.InsightsRow
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.sleep.isEmoji
import com.wolfberserkr.huginn.core.work.notificationText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class InsightTextTest {
    private val zone = ZoneId.of("America/Aruba")
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()

    private val signs = listOf(InsightSign("rhr", 7.0, "resting HR +7 bpm"), InsightSign("hrv", -22.0, "HRV -22%"), InsightSign("resp", 1.4, "breathing +1.4/min"))
    private val watch = InsightIllness("watch", "2026-12-07", signs)
    private val heat = InsightHeat(20, "low", 2, "Heat acclimation 20% (low), 2 hot rides in 2 weeks", "Keep hot rides shorter and easier, and drink more.")
    private val pattern = InsightPattern("sleepByShift", "You sleep 1.4 h less before morning shifts (6.1 h vs 7.5 h on days off).", "From 6 and 8 days in the last 90.")
    private fun snap(data: InsightsData?) = Snapshot(
        today = null, stats = emptyList(), history = emptyList(), fetchedAt = 0,
        insights = data?.let { InsightsRow(it, "2026-12-07T13:30:00Z") },
    )

    @Test fun illnessCardForTodayOrYesterday() {
        val s = snap(InsightsData(illness = watch))
        val expected = IllnessCard(
            "Possible illness",
            listOf("Resting HR +7 bpm, HRV -22%, breathing +1.4/min vs your normal.", "Rest, drink more, keep training easy today."),
        )
        assertEquals(expected, illnessCard(s, at("2026-12-07T09:00"), zone))
        assertEquals(expected, illnessCard(s, at("2026-12-08T09:00"), zone)) // judged yesterday
        assertNull(illnessCard(s, at("2026-12-09T09:00"), zone)) // too old
        assertNull(illnessCard(snap(InsightsData(illness = watch.copy(status = "clear"))), at("2026-12-07T09:00"), zone))
        assertNull(illnessCard(snap(InsightsData(illness = watch.copy(date = null))), at("2026-12-07T09:00"), zone))
        assertNull(illnessCard(snap(null), at("2026-12-07T09:00"), zone))
    }

    @Test fun heatLinesWithAdviceWhenLow() {
        assertEquals(listOf(heat.text, heat.advice!!), heatLines(snap(InsightsData(heat = heat))))
        assertEquals(listOf("Heat acclimation 80% (acclimated), 9 hot rides in 2 weeks"),
            heatLines(snap(InsightsData(heat = InsightHeat(80, "acclimated", 9, "Heat acclimation 80% (acclimated), 9 hot rides in 2 weeks")))))
        assertEquals(emptyList(), heatLines(snap(null)))
    }

    @Test fun patternLinesOrTheWait() {
        assertEquals(listOf(pattern.text to pattern.detail), patternLines(snap(InsightsData(patterns = listOf(pattern)))))
        val wait = listOf("Patterns appear after a few weeks of data." to "")
        assertEquals(wait, patternLines(snap(InsightsData())))
        assertEquals(wait, patternLines(snap(null)))
    }

    @Test fun noPatternsAfterWeeksOfDataSaysSoInsteadOfWaiting() {
        val weeks = snap(InsightsData()).copy(history = (1..28).map { DayRow("2026-11-%02d".format(it)) })
        assertEquals(listOf("No clear patterns in your data yet." to ""), patternLines(weeks))
        val young = snap(InsightsData()).copy(history = (1..27).map { DayRow("2026-11-%02d".format(it)) })
        assertEquals(listOf("Patterns appear after a few weeks of data." to ""), patternLines(young))
    }

    @Test fun illnessNotification() {
        val payload = JsonObject(mapOf("signs" to JsonArray(signs.take(2).map { s ->
            JsonObject(mapOf("metric" to JsonPrimitive(s.metric), "delta" to JsonPrimitive(s.delta), "text" to JsonPrimitive(s.text)))
        })))
        val e = EventRow("1", "illness_watch", "", "2026-12-07", payload, "2026-12-07T13:30:00Z", "2026-12-07T13:30:00Z")
        assertEquals("Possible illness" to "Resting HR +7 bpm, HRV -22% vs your normal. Rest, drink more, keep training easy today.", notificationText(e))
        assertEquals("Possible illness" to "Rest, drink more, keep training easy today.", notificationText(e.copy(payload = JsonObject(emptyMap()))))
    }

    @Test fun noEmoji() {
        val s = snap(InsightsData(illness = watch, heat = heat, patterns = listOf(pattern)))
        val texts = illnessCard(s, at("2026-12-07T09:00"), zone)!!.let { listOf(it.title) + it.lines } +
            heatLines(s) + patternLines(s).flatMap { listOf(it.first, it.second) }
        texts.forEach { t -> assertFalse(t.codePoints().anyMatch(::isEmoji), "emoji in: $t") }
    }
}
