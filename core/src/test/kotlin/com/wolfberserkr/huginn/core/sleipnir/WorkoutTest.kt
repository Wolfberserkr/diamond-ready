package com.wolfberserkr.huginn.core.sleipnir

import com.wolfberserkr.huginn.core.data.PlanStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkoutTest {
    // Hill repeats, week 1: warm-up 15′, 4 × (Climb 3′ Z4, Easy 3′30″), cool-down 10′. 51 minutes.
    private val h1 = buildList {
        add(PlanStep("Warm-up", 900, 2, 115, 135, "warmup"))
        for (i in 1..4) {
            add(PlanStep("Climb", 180, 4, 151, 167, "interval", i, 4))
            add(PlanStep("Easy", 210, 2, 90, 135, "recovery", i, 4))
        }
        add(PlanStep("Cool-down", 600, 2, 115, 135, "cooldown"))
    }

    @Test fun collapsesTheRepeatGroupIntoOneRow() {
        val rows = stepRows(h1)
        assertEquals(3, rows.size)
        assertEquals(StepRow("Warm-up", "15′", "Z2 · 115–135 bpm", 2), rows[0])
        assertEquals(StepRow("Climb ×4", "4 × 3′ / 3′30″", "Z4 · 151–167 bpm", 4), rows[1])
        assertEquals(StepRow("Cool-down", "10′", "Z2 · 115–135 bpm", 2), rows[2])
    }

    @Test fun keepsTwoBackToBackGroupsApart() {
        val sprints = (1..2).flatMap { listOf(PlanStep("Sprint", 30, 5, 168, 186, "interval", it, 2), PlanStep("Easy", 150, 1, 90, 114, "recovery", it, 2)) }
        val rows = stepRows(sprints + sprints)
        assertEquals(listOf("Sprint ×2", "Sprint ×2"), rows.map { it.name })
        assertEquals("2 × 30″ / 2′30″", rows[0].duration)
    }

    @Test fun givesOneZoneBlockPerStep() {
        val blocks = zoneBlocks(h1)
        assertEquals(10, blocks.size)
        assertEquals(ZoneBlock(15.0, 2), blocks[0])
        assertEquals(ZoneBlock(3.0, 4), blocks[1])
        assertEquals(ZoneBlock(3.5, 2), blocks[2])
    }

    @Test fun formatsDurationsAndTargets() {
        assertEquals("15′", durationText(900))
        assertEquals("3′30″", durationText(210))
        assertEquals("30″", durationText(30))
        assertEquals("1h 30′", durationText(5400))
        assertEquals("Z2", targetText(PlanStep("Trail", 2700, 2, null, null, "interval")))
    }

    @Test fun cursorAtTheStart() {
        val c = stepCursor(h1, 0)!!
        assertEquals(0, c.index)
        assertEquals(10, c.total)
        assertEquals("Warm-up", c.name)
        assertEquals(900, c.secLeft)
        assertEquals(0f, c.progress)
        assertEquals("Climb 3′", c.next)
    }

    @Test fun cursorInsideTheRepeatGroup() {
        val c = stepCursor(h1, 1000)!!
        assertEquals(1, c.index)
        assertEquals("Climb 1 of 4", c.name)
        assertEquals(4, c.zone)
        assertEquals(80, c.secLeft)
        assertEquals("Easy 3′30″", c.next)
        assertEquals(100f / 180f, c.progress)
        assertEquals(false, c.done)
    }

    @Test fun cursorPastTheEndIsDone() {
        val c = stepCursor(h1, 10_000)!!
        assertTrue(c.done)
        assertNull(c.next)
        assertEquals(c.total - 1, c.index)
        assertEquals(0, c.secLeft)
        assertEquals(1f, c.progress)
        assertTrue(stepCursor(h1, 3060)!!.done) // exactly the end
    }

    @Test fun cursorOnTheLastStepHasNoNext() {
        val c = stepCursor(h1, 3000)!!
        assertEquals(9, c.index)
        assertNull(c.next)
        assertEquals(60, c.secLeft)
    }

    @Test fun noStepsGiveNothing() {
        assertEquals(emptyList(), stepRows(emptyList()))
        assertEquals(emptyList(), zoneBlocks(emptyList()))
        assertNull(stepCursor(emptyList(), 0))
        assertEquals(0, totalMinutes(emptyList()))
    }

    @Test fun totalsAndMinutesInZone() {
        assertEquals(51, totalMinutes(h1))
        assertEquals(12, minutesInZone(h1, 4))
        assertEquals(39, minutesInZone(h1, 2))
    }
}
