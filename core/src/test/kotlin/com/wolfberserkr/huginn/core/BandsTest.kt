package com.wolfberserkr.huginn.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BandsTest {
    @Test
    fun parsesKnownBandNames() {
        assertEquals(Band.READY, Band.parse("ready"))
        assertEquals(Band.MODERATE, Band.parse("moderate"))
        assertEquals(Band.LOW, Band.parse("low"))
    }

    @Test
    fun parseRejectsNullAndUnknown() {
        assertNull(Band.parse(null))
        assertNull(Band.parse("x"))
    }

    @Test
    fun lowColorIsRed() {
        assertEquals(0xFFE5322DL, Band.LOW.argb)
    }

    @Test
    fun bandForScoreUsesThresholds() {
        assertEquals(Band.READY, Band.forScore(100))
        assertEquals(Band.READY, Band.forScore(75))
        assertEquals(Band.MODERATE, Band.forScore(74))
        assertEquals(Band.MODERATE, Band.forScore(50))
        assertEquals(Band.LOW, Band.forScore(49))
        assertEquals(Band.LOW, Band.forScore(0))
    }
}
