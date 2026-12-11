package com.wolfberserkr.huginn.core.sleipnir

import kotlin.test.Test
import kotlin.test.assertEquals

class FormTest {
    @Test fun labelsTheBoundaries() {
        assertEquals(FormLabel.FRESH, formLabel(6.0))
        assertEquals(FormLabel.PRODUCTIVE, formLabel(5.0))
        assertEquals(FormLabel.PRODUCTIVE, formLabel(-30.0))
        assertEquals(FormLabel.OVERREACHING, formLabel(-30.1))
        assertEquals("overreaching", FormLabel.OVERREACHING.text)
    }

    @Test fun signsWithARealMinus() {
        assertEquals("−13", signed(-13.2))
        assertEquals("+5", signed(4.6))
        assertEquals("0", signed(0.0))
        assertEquals("0", signed(-0.4)) // rounds to zero: no "−0"
    }
}
