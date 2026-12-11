package com.wolfberserkr.huginn.core.sleipnir

import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class UnitsTest {
    private val original = Locale.getDefault()

    @AfterTest fun restore() = Locale.setDefault(original)

    @Test fun readsTheWireValue() {
        assertEquals(Units.MI, Units.of("mi"))
        assertEquals(Units.KM, Units.of("km"))
        assertEquals(Units.KM, Units.of(null))
        assertEquals(Units.KM, Units.of("yards"))
    }

    @Test fun formatsDistanceAndSpeed() {
        assertEquals("34.2", distanceText(34200.0, Units.KM))
        assertEquals("21.3", distanceText(34200.0, Units.MI))
        assertEquals("15.5", speedText(15.5, Units.KM))
        assertEquals("9.6", speedText(15.5, Units.MI))
        assertEquals("km", unitLabel(Units.KM))
        assertEquals("mi", unitLabel(Units.MI))
    }

    @Test fun usesAPointWhateverTheDeviceLocale() {
        Locale.setDefault(Locale.GERMANY)
        assertEquals("34.2", distanceText(34200.0, Units.KM))
    }
}
