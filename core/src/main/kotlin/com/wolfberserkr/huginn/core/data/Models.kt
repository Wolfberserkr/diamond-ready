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
data class DayMetrics(
    val hrv: Double? = null, val rhr: Double? = null, val sleepH: Double? = null, val bodyBattery: Double? = null,
    /** Sleep stages in minutes, and the sleep window as ISO instants (from Garmin, via the server). */
    val deepMin: Double? = null, val remMin: Double? = null, val lightMin: Double? = null, val awakeMin: Double? = null,
    val sleepStart: String? = null, val sleepEnd: String? = null,
)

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
 * [plans] and [shifts] (Jarvis's sleep plans and the upcoming roster), [ride] (ride weather) and [insights] follow
 * the same null-means-not-loaded rule.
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
    val plans: List<PlanRow>? = null,
    val shifts: List<ShiftRow>? = null,
    val ride: List<RideRow>? = null,
    val insights: InsightsRow? = null,
    // Sleipnir. Null = not loaded (an older cache, or the read failed); a refresh keeps the previous value.
    /** `sleipnir_plan`, Monday of this week .. +13 days, oldest first. */
    val week: List<PlanDayRow>? = null,
    /** `sleipnir_rides` with a detail, the last 30 days, newest first. */
    val rides: List<RideDetailRow>? = null,
    /** `sleipnir_daily_load`, the last 60 days, oldest first. */
    val load: List<DailyLoadRow>? = null,
    val prefs: SleipnirPrefs? = null,
    val sync: SyncTimes? = null,
)

/** The `huginn_insights` row: [data] is rewritten whole by every server compute at [computedAt]. */
@Serializable
data class InsightsRow(val data: InsightsData, @SerialName("computed_at") val computedAt: String)

@Serializable
data class InsightsData(
    val illness: InsightIllness? = null,
    val heat: InsightHeat? = null,
    val patterns: List<InsightPattern> = emptyList(),
)

/** [status] is watch, clear or calibrating; [date] is the health day it was judged on. */
@Serializable
data class InsightIllness(val status: String, val date: String? = null, val signs: List<InsightSign> = emptyList())

/** [metric] is rhr, hrv or resp; [delta] is bpm, percent or breaths per minute against the owner's normal. */
@Serializable
data class InsightSign(val metric: String, val delta: Double, val text: String)

/** Heat acclimation: [level] 0–100, [status] low, building, acclimated or unknown. */
@Serializable
data class InsightHeat(val level: Int, val status: String, val hotRides: Int = 0, val text: String, val advice: String? = null)

@Serializable
data class InsightPattern(val id: String, val text: String, val detail: String)

/**
 * A `life_ride_weather` row from Jarvis: the best daylight ride on [localDate] ([rideFrom]..[rideTo], ISO instants;
 * null when nothing fits around the shifts and sleep), how it will feel, and the day's UV 8+ and rain warnings.
 * [verdict] is good, ok or hard. [fetchedAt] is when the forecast was fetched.
 */
@Serializable
data class RideRow(
    @SerialName("local_date") val localDate: String,
    @SerialName("ride_from") val rideFrom: String? = null,
    @SerialName("ride_to") val rideTo: String? = null,
    @SerialName("ride_minutes") val rideMinutes: Int? = null,
    @SerialName("ride_code") val rideCode: String? = null,
    val verdict: String? = null,
    @SerialName("feels_max") val feelsMax: Int? = null,
    @SerialName("wind_kmh") val windKmh: Int? = null,
    @SerialName("gust_kmh") val gustKmh: Int? = null,
    @SerialName("wind_dir") val windDir: String? = null,
    @SerialName("uv_max") val uvMax: Int? = null,
    @SerialName("rain_pct") val rainPct: Int? = null,
    @SerialName("uv_from") val uvFrom: String? = null,
    @SerialName("uv_to") val uvTo: String? = null,
    @SerialName("uv_peak") val uvPeak: Int? = null,
    @SerialName("rain_from") val rainFrom: String? = null,
    @SerialName("rain_to") val rainTo: String? = null,
    @SerialName("rain_peak") val rainPeak: Int? = null,
    @SerialName("fetched_at") val fetchedAt: String,
)

/**
 * A `life_day_plan` row from Jarvis: the sleep that ends on [localDate]. [bedAt] is the bedtime before it (the night
 * before, or the morning after a night shift); [wakeAt] is on [localDate]. Times are ISO instants. [windDownAt] and
 * [caffeineBy] are null on rows planned before the server stored them; a row without [wakeAt] or [bedAt] is skipped.
 */
@Serializable
data class PlanRow(
    @SerialName("local_date") val localDate: String,
    @SerialName("shift_kind") val shiftKind: String? = null,
    @SerialName("wake_at") val wakeAt: String? = null,
    @SerialName("bed_at") val bedAt: String? = null,
    @SerialName("nap_from") val napFrom: String? = null,
    @SerialName("nap_to") val napTo: String? = null,
    @SerialName("wind_down_at") val windDownAt: String? = null,
    @SerialName("caffeine_by") val caffeineBy: String? = null,
)

/** A confirmed `life_shifts` row: ISO instants and the roster's label ("Night", "Double (DS)", ...). */
@Serializable
data class ShiftRow(
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val kind: String = "",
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
