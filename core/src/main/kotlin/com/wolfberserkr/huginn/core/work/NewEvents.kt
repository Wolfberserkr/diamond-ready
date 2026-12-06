package com.wolfberserkr.huginn.core.work

import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.insights.ILLNESS_ADVICE
import com.wolfberserkr.huginn.core.insights.ILLNESS_TITLE
import com.wolfberserkr.huginn.core.insights.signsSentence
import com.wolfberserkr.huginn.core.ui.statName
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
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

private val IDLE_PHRASE = mapOf(
    "str" to "no gym sessions",
    "end" to "no rides",
    "rec" to "no restful nights",
    "dis" to "no plan days done",
    "phy" to "no weigh-ins",
    "ord" to "no tasks done",
)

/** (title, body) for a local notification, mirroring the backend's Telegram text; body is "" when there is none. Never throws. */
fun notificationText(e: EventRow): Pair<String, String> {
    val name = statName(e.stat) ?: "A stat"
    val p = e.payload
    return when (e.kind) {
        "level_up" -> (p.int("level")?.let { "$name reached level $it" } ?: "$name leveled up") to ""
        "overall_level_up" -> (p.int("level")?.let { "Overall level $it" } ?: "Overall level up") to ""
        "fading" -> {
            val days = p.int("idleDays")
            val idle = IDLE_PHRASE[e.stat]?.replaceFirstChar { it.uppercase() } ?: "No XP"
            "$name is fading" to (if (days != null) "$idle for $days days" else idle)
        }
        "low_forecast" -> {
            val score = p.int("score")
            (if (score != null) "Tomorrow \u2248 $score" else "Low readiness tomorrow") to
                (p["why"]?.jsonPrimitive?.contentOrNull ?: "")
        }
        "illness_watch" -> {
            val texts = runCatching {
                p["signs"]?.jsonArray?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            }.getOrNull().orEmpty()
            ILLNESS_TITLE to listOfNotNull(signsSentence(texts), ILLNESS_ADVICE).joinToString(" ")
        }
        else -> "Huginn update" to ""
    }
}
