package com.wolfberserkr.huginn.core.sleipnir

import java.util.Locale

/** Distance units from `sleipnir_prefs.units`. Elevation is always metres. */
enum class Units {
    KM, MI;

    companion object {
        /** "mi" → [MI]; anything else, or nothing, → [KM]. */
        fun of(wire: String?): Units = if (wire == "mi") MI else KM
    }
}

private const val MI_PER_KM = 0.621371

private fun oneDecimal(v: Double) = String.format(Locale.US, "%.1f", v)

/** 34200.0 m → "34.2" (km) or "21.3" (mi). */
fun distanceText(meters: Double, u: Units): String =
    oneDecimal(if (u == Units.MI) meters / 1000.0 * MI_PER_KM else meters / 1000.0)

fun unitLabel(u: Units): String = if (u == Units.MI) "mi" else "km"

/** 15.5 km/h → "15.5" (km/h) or "9.6" (mph). */
fun speedText(kmh: Double, u: Units): String = oneDecimal(if (u == Units.MI) kmh * MI_PER_KM else kmh)
