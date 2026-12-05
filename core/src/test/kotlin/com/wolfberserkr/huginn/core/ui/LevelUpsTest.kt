package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.StatRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LevelUpsTest {
    private fun rows(vararg levels: Pair<String, Int>) = levels.map { (k, l) -> StatRow(k, 0.0, l) }
    private val base = rows("str" to 3, "end" to 3, "rec" to 3, "dis" to 3, "phy" to 3, "ord" to 3, "all" to 3)

    private fun bump(vararg ups: Pair<String, Int>) =
        base.map { r -> ups.firstOrNull { it.first == r.stat }?.let { r.copy(level = it.second) } ?: r }

    @Test fun nullPreviousGivesNone() = assertTrue(levelUps(null, base).isEmpty())

    @Test fun sameLevelsGiveNone() = assertTrue(levelUps(base, base).isEmpty())

    @Test fun oneStatUp() = assertEquals(listOf(LevelUp("str", "STRENGTH", 4)), levelUps(base, bump("str" to 4)))

    @Test fun multipleInStatOrderOverallLast() =
        assertEquals(listOf("str", "ord", "all"), levelUps(base, bump("all" to 4, "ord" to 4, "str" to 4)).map { it.key })

    @Test fun levelDownIgnored() = assertTrue(levelUps(bump("str" to 4), base).isEmpty())

    @Test fun statMissingFromPreviousIgnored() =
        assertTrue(levelUps(base.filterNot { it.stat == "str" }, bump("str" to 4)).isEmpty())

    @Test fun jumpTwoLevelsReportsNewLevel() = assertEquals(5, levelUps(base, bump("str" to 5)).single().level)

    @Test fun messageText() {
        assertEquals("STRENGTH reached level 4", LevelUp("str", "STRENGTH", 4).message())
        assertEquals("OVERALL reached level 7", levelUps(base, bump("all" to 7)).single().message())
    }
}
