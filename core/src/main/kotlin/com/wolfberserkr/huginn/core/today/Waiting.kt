package com.wolfberserkr.huginn.core.today

import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Snapshot

/**
 * The new day starts at the planned wake, but its readiness waits for last night's sleep data (Jarvis syncs Garmin
 * every 3 hours, and never while the phone is offline). Until then, the best number is the forecast made yesterday
 * for today. Null once readiness is in, or when no forecast for today was made.
 */
fun expectedToday(s: Snapshot?): Forecast? {
    val today = s?.today ?: return null
    if (today.readiness != null) return null
    return s.history.firstNotNullOfOrNull { row -> row.forecast?.takeIf { it.forDate == today.localDate } }
}

/** Shown on Today in place of the dial while today's readiness waits for sleep data; empty once it is in. */
fun waitingLines(s: Snapshot?): List<String> {
    val today = s?.today ?: return emptyList()
    if (today.readiness != null) return emptyList()
    return listOfNotNull(
        "Waiting for last night's sleep data.",
        expectedToday(s)?.let { "Expected today: ${it.score}, ${it.band} (yesterday's forecast)." },
    )
}
