package com.wolfberserkr.huginn.core.sleipnir

data class LatLng(val lat: Double, val lng: Double)

/**
 * Decodes a Google encoded polyline (precision 5), as Strava's `summary_polyline`. A truncated or damaged string
 * gives the points before the break; it never throws.
 */
fun decodePolyline(encoded: String): List<LatLng> {
    val points = mutableListOf<LatLng>()
    var i = 0
    var lat = 0
    var lng = 0
    // One signed varint: 5-bit chunks offset by 63, a set 0x20 bit meaning "more". Null when the string ends mid-value.
    fun next(): Int? {
        var result = 0
        var shift = 0
        while (i < encoded.length && shift <= 30) {
            val b = encoded[i++].code - 63
            if (b < 0 || b > 63) return null
            result = result or ((b and 0x1f) shl shift)
            shift += 5
            if (b < 0x20) return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        return null
    }
    while (i < encoded.length) {
        val dLat = next() ?: break
        val dLng = next() ?: break
        lat += dLat
        lng += dLng
        points += LatLng(lat / 1e5, lng / 1e5)
    }
    return points
}
