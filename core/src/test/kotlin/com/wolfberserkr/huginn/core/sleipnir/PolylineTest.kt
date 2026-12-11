package com.wolfberserkr.huginn.core.sleipnir

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PolylineTest {
    // Google's documented example.
    private val example = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"

    private fun near(a: LatLng, lat: Double, lng: Double) = assertTrue(abs(a.lat - lat) < 1e-6 && abs(a.lng - lng) < 1e-6, "$a")

    @Test fun decodesGooglesExample() {
        val pts = decodePolyline(example)
        assertEquals(3, pts.size)
        near(pts[0], 38.5, -120.2)
        near(pts[1], 40.7, -120.95)
        near(pts[2], 43.252, -126.453)
    }

    @Test fun aTruncatedStringKeepsThePointsBeforeTheBreak() {
        val pts = decodePolyline(example.take(10))
        assertEquals(1, pts.size)
        near(pts[0], 38.5, -120.2)
        assertEquals(1, decodePolyline(example.take(13)).size) // cut inside the second point's latitude
    }

    @Test fun emptyAndGarbageGiveNoPoints() {
        assertEquals(emptyList(), decodePolyline(""))
        assertEquals(emptyList(), decodePolyline("~~~~"))
    }
}
