package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.ui.statName
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.OffsetDateTime

/** Parses an ISO-8601 timestamp (any offset format Postgres may use) to epoch millis, or null if unparseable. */
internal fun instantMillis(iso: String): Long? =
    runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()

/**
 * Events with `sendAfter` after [lastSeenSendAfter], oldest first, one per id. Compared as instants, not strings.
 * A null (or unparseable) mark returns nothing: the first launch must not flood the phone.
 */
fun newEvents(events: List<EventRow>, lastSeenSendAfter: String?): List<EventRow> {
    val mark = lastSeenSendAfter?.let(::instantMillis) ?: return emptyList()
    return events
        .mapNotNull { e -> instantMillis(e.sendAfter)?.takeIf { it > mark }?.let { it to e } }
        .sortedBy { it.first }
        .map { it.second }
        .distinctBy { it.id }
}

/** The `sendAfter` of the latest event, as originally written, or null when there are none parseable. */
internal fun maxSendAfter(events: List<EventRow>): String? =
    events.mapNotNull { e -> instantMillis(e.sendAfter)?.let { it to e.sendAfter } }.maxByOrNull { it.first }?.second

private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.let { it.intOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toInt() }

/** (title, body) for a local notification. Mirrors the backend's Telegram texts; never throws on odd payloads. */
fun notificationText(e: EventRow): Pair<String, String> {
    val name = statName(e.stat) ?: "A stat"
    val p = e.payload
    return when (e.kind) {
        "level_up" -> {
            val level = p.int("level")
            (if (level != null) "$name reached level $level" else "$name leveled up") to "Keep it going"
        }
        "overall_level_up" -> {
            val level = p.int("level")
            (if (level != null) "Level $level" else "Overall level up") to "Your overall level went up"
        }
        "fading" -> {
            val days = p.int("idleDays")
            "$name is fading" to (if (days != null) "No XP for $days days" else "No recent XP")
        }
        "low_forecast" -> {
            val score = p.int("score")
            (if (score != null) "Tomorrow ≈ $score" else "Low readiness tomorrow") to
                (p["why"]?.jsonPrimitive?.contentOrNull ?: "Plan an easier day")
        }
        else -> "Huginn" to "You have a new update"
    }
}
