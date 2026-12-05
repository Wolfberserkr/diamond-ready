package com.wolfberserkr.huginn.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HexagonTest {
    private val keys = listOf("str" to "Strength", "end" to "Endurance", "rec" to "Recovery", "dis" to "Discipline", "phy" to "Physique", "ord" to "Order")
    private fun cards(level: Int = 3, progress: Float = 0f) = keys.map { (k, l) -> StatCard(k, l, level, progress, false, null) }

    @Test fun emptyIsNull() = assertNull(hexagon(emptyList()))

    @Test fun sixAxesInStatOrderWithTags() =
        assertEquals(listOf("STR", "END", "REC", "DIS", "PHY", "ORD"), hexagon(cards())!!.axes.map { it.tag })

    @Test fun valueIsLevelPlusProgress() = assertEquals(3.5f, hexagon(cards(3, 0.5f))!!.axes.first().value)

    @Test fun scaleMaxAtLeastFive() = assertEquals(5, hexagon(cards(3))!!.scaleMax)

    @Test fun scaleMaxRoundsUp() = assertEquals(7, hexagon(cards(6, 0.2f))!!.scaleMax)

    @Test fun fadingCarried() {
        val c = cards().mapIndexed { i, card -> if (i == 2) card.copy(fading = true) else card }
        assertEquals(listOf(false, false, true, false, false, false), hexagon(c)!!.axes.map { it.fading })
    }
}
