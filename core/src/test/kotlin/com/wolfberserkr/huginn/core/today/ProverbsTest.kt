package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.sleep.isEmoji
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProverbsTest {
    private val lines = List(100) { "Line $it" }
    private val day = LocalDate.parse("2026-12-07")

    @Test fun sameAllDay() = assertEquals(proverbFor(day, lines), proverbFor(LocalDate.parse("2026-12-07"), lines))

    @Test fun noRepeatWithinN() {
        val picked = (0 until lines.size).map { proverbFor(day.plusDays(it.toLong()), lines) }
        assertEquals(lines.size, picked.toSet().size)
    }

    @Test fun noRepeatWhenCountIsAMultipleOf37() {
        val l74 = List(74) { "Line $it" }
        assertEquals(74, (0 until 74).map { proverbFor(day.plusDays(it.toLong()), l74) }.toSet().size)
    }

    @Test fun datesBeforeTheEpochStillPick() = assertTrue(proverbFor(LocalDate.parse("1960-01-01"), lines) in lines)

    @Test fun noLinesGivesNull() = assertNull(proverbFor(day, emptyList()))

    @Test fun builtInLinesFollowTheRules() {
        PROVERBS.forEach { p ->
            assertTrue(p.length in 1..220, "too long: $p")
            assertFalse('[' in p || ']' in p, "bracket: $p")
            assertFalse(p.codePoints().anyMatch(::isEmoji), "emoji: $p")
        }
    }
}
