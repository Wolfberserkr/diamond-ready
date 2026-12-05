package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.StatRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsMappingTest {
    private fun row(stat: String, xp: Double = 0.0, level: Int = 1, fading: Boolean = false, eta: String? = null) =
        StatRow(stat, xp, level, null, fading, eta)

    @Test fun progressIsShareOfTheWayBetweenLevelThresholds() {
        val card = statCards(listOf(row("str", xp = 175.0, level = 2, eta = "2026-12-13"))).single()
        assertEquals(0.5f, card.progress)
        assertEquals(2, card.level)
        assertEquals("Strength", card.label)
        assertEquals("2026-12-13", card.eta)
    }

    @Test fun ordersCardsRegardlessOfInputOrderAndSkipsMissingStats() {
        val shuffled = listOf("ord", "str", "rec", "phy", "end", "dis", "all").map { row(it) }
        assertEquals(listOf("str", "end", "rec", "dis", "phy", "ord"), statCards(shuffled).map { it.key })
        assertEquals(listOf("Strength", "Endurance", "Recovery", "Discipline", "Physique", "Order"), statCards(shuffled).map { it.label })
        assertEquals(listOf("str"), statCards(listOf(row("ord").copy(stat = "zzz"), row("str"))).map { it.key })
    }

    @Test fun progressIsClampedAndFadingPasses() {
        val over = statCards(listOf(row("end", xp = 9999.0, level = 2, fading = true))).single()
        assertEquals(1f, over.progress)
        assertTrue(over.fading)
        val under = statCards(listOf(row("end", xp = 0.0, level = 3))).single()
        assertEquals(0f, under.progress)
    }

    @Test fun levelOneStartsAtZero() {
        // k=25: level 1 spans 0..100.
        assertEquals(0.25f, statCards(listOf(row("rec", xp = 25.0, level = 1))).single().progress)
    }

    @Test fun overallUsesSixTimesK() {
        // k=150: level 2 spans 600..1500; 1050 is halfway.
        val o = overall(listOf(row("str"), row("all", xp = 1050.0, level = 2)))!!
        assertEquals("all", o.key)
        assertEquals("LVL", o.label)
        assertEquals(0.5f, o.progress)
        assertNull(overall(listOf(row("str"))))
    }
}
