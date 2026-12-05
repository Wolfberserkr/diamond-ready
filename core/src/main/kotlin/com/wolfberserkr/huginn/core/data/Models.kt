package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Json config for backend rows and the on-disk snapshot cache: tolerant of columns/keys the app does not model. */
val HuginnJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

// jsonb contents are camelCase; table columns are snake_case (mapped with @SerialName).

@Serializable
data class Readiness(val score: Int, val band: String, val why: List<String> = emptyList(), val calibrating: Boolean = false)

@Serializable
data class Forecast(val forDate: String, val score: Int, val band: String, val why: String = "")

@Serializable
data class ChecklistItem(
    val id: String,
    val group: String,
    val label: String,
    val done: Boolean,
    val auto: Boolean,
    val tappable: Boolean,
)

@Serializable
data class DayMetrics(val hrv: Double? = null, val rhr: Double? = null, val sleepH: Double? = null, val bodyBattery: Double? = null)

/** A `huginn_days` row. */
@Serializable
data class DayRow(
    @SerialName("local_date") val localDate: String,
    val readiness: Readiness? = null,
    val forecast: Forecast? = null,
    val checklist: List<ChecklistItem> = emptyList(),
    val metrics: DayMetrics? = null,
)

/** A `huginn_stats` row. [stat] is one of str/end/rec/dis/phy/ord, or "all" for the overall level. */
@Serializable
data class StatRow(
    val stat: String,
    val xp: Double,
    val level: Int,
    @SerialName("last_xp_date") val lastXpDate: String? = null,
    val fading: Boolean = false,
    @SerialName("next_level_eta") val nextLevelEta: String? = null,
)

/** A `huginn_events` row. [stat] is "" when the event has none. */
@Serializable
data class EventRow(
    val id: String,
    val kind: String,
    val stat: String = "",
    @SerialName("local_date") val localDate: String,
    val payload: JsonObject = JsonObject(emptyMap()),
    @SerialName("send_after") val sendAfter: String,
    @SerialName("created_at") val createdAt: String,
)

/**
 * [today] is the newest `huginn_days` row (the server's wake-to-wake day); [history] is newest first.
 * [weighIns] are the owner's weigh-ins in the fetched window (oldest first); [bodyFat] is read on the phone from
 * Health Connect. Both default to empty so an older cache still decodes. [xp] is the last 30 days of the XP ledger,
 * or null when it has not been loaded (a failed read, or a cache from before it existed): not the same as no XP.
 */
@Serializable
data class Snapshot(
    val today: DayRow?,
    val stats: List<StatRow>,
    val history: List<DayRow>,
    val fetchedAt: Long,
    val weighIns: List<WeighIn> = emptyList(),
    val bodyFat: List<BodyFatPoint> = emptyList(),
    val xp: List<XpRow>? = null,
)

/** A `huginn_xp` ledger row: XP a stat earned (or lost to decay, negative) from one [source] on [localDate]. */
@Serializable
data class XpRow(
    @SerialName("local_date") val localDate: String,
    val stat: String,
    val amount: Double,
    val source: String,
    val ref: String = "",
)

/** Body-fat readings from the phone; null when unavailable (not installed, not granted, read failed). */
fun interface BodyFatSource {
    suspend fun read(): List<BodyFatPoint>?
}

/** One Health Connect body-fat reading: the Aruba local [date] and percent to 0.1. */
@Serializable
data class BodyFatPoint(val date: String, val pct: Double)
