package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// Sleipnir rows. The server (huginn compute) writes them display-ready; the app only reads them.
// Columns are snake_case; the jsonb inside (`data`, `detail`) is camelCase.

/** One workout step, repeat groups already expanded: [rep] runs 1..[reps] inside a group. [zone] is Viking's 1–5. */
@Serializable
data class PlanStep(
    val name: String, val sec: Int, val zone: Int, val lo: Int? = null, val hi: Int? = null,
    val kind: String, val rep: Int? = null, val reps: Int? = null,
)

@Serializable
data class PlanExercise(val name: String, val sets: Int, val reps: Int, val kg: Double? = null, val note: String = "")

/** The ride was swapped from [from] (a ride code) for [reason]. */
@Serializable
data class PlanMoved(val from: String, val reason: String)

@Serializable
data class PhaseRef(val key: String, val name: String, val weeks: Int)

/** The Viking phase [key] ([name]), plan week [week], [weeks] weeks in this phase; [phases] lists all five in order. */
@Serializable
data class PlanPhase(val key: String, val name: String, val week: Int, val weeks: Int, val phases: List<PhaseRef> = emptyList())

/** What was logged that day: a Viking ride doc id and/or workout doc id. */
@Serializable
data class PlanDone(val rideId: String? = null, val workout: String? = null)

/** A `sleipnir_plan.data`. [kind] is ride, gym or rest. */
@Serializable
data class PlanDayData(
    val kind: String,
    val title: String,
    val subtitle: String = "",
    val minutes: Int = 0,
    val code: String? = null,
    val moved: PlanMoved? = null,
    val steps: List<PlanStep> = emptyList(),
    val exercises: List<PlanExercise> = emptyList(),
    val estLoad: Int = 0,
    val onWatch: Boolean = false,
    val done: PlanDone? = null,
    val phase: PlanPhase? = null,
)

/** A `sleipnir_plan` row. */
@Serializable
data class PlanDayRow(@SerialName("local_date") val localDate: String, val data: PlanDayData)

/** A Strava segment effort; [deltaS] is against the best earlier effort (null the first time). */
@Serializable
data class Segment(
    val id: String, val name: String, val distanceM: Double, val elapsedS: Int,
    val prRank: Int? = null, val komRank: Int? = null, val deltaS: Int? = null,
)

/** A `sleipnir_rides.detail`. [zoneS] is seconds in zones 1–5, or empty when Garmin gave no zones. */
@Serializable
data class RideDetail(
    val title: String,
    val startedAt: String? = null,
    val distanceM: Double? = null,
    val movingS: Int? = null,
    val elevGainM: Double? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val load: Double? = null,
    val te: Double? = null,
    val zoneS: List<Int> = emptyList(),
    val polyline: String? = null,
    val elevProfile: List<Double> = emptyList(),
    val segments: List<Segment> = emptyList(),
    val bestSegmentIdx: Int? = null,
    val jarvisNote: String = "",
    val stravaUrl: String? = null,
)

/** A `sleipnir_rides` row with its computed detail. [rideId] is the Viking ride doc id. */
@Serializable
data class RideDetailRow(
    @SerialName("ride_id") val rideId: String,
    @SerialName("local_date") val localDate: String,
    val detail: RideDetail,
    @SerialName("updated_at") val updatedAt: String,
)

/** A `sleipnir_daily_load` row: training load, fitness (CTL), fatigue (ATL) and form (CTL − ATL). */
@Serializable
data class DailyLoadRow(
    @SerialName("local_date") val localDate: String,
    @SerialName("ride_load") val rideLoad: Double,
    @SerialName("gym_load") val gymLoad: Double,
    val load: Double,
    val ctl: Double,
    val atl: Double,
    val form: Double,
)

/** The `sleipnir_prefs` row; no row means these defaults. */
@Serializable
data class SleipnirPrefs(
    @SerialName("jarvis_may_adjust") val jarvisMayAdjust: Boolean = true,
    @SerialName("mirror_telegram") val mirrorTelegram: Boolean = true,
    val units: String = "km",
)

/** The prefs from a `sleipnir_prefs` select: its first row, or the defaults when the owner never saved one. */
fun prefsFromRows(raw: String): SleipnirPrefs =
    HuginnJson.decodeFromString(ListSerializer(SleipnirPrefs.serializer()), raw).firstOrNull() ?: SleipnirPrefs()

/** Newest day first; within a day the latest start first, rides without a start time last. */
fun newestRidesFirst(rows: List<RideDetailRow>): List<RideDetailRow> =
    rows.sortedWith(
        compareByDescending<RideDetailRow> { it.localDate }
            .thenBy { it.detail.startedAt == null }
            .thenByDescending { it.detail.startedAt },
    )

/** Newest ingest times (ISO instants); null when that source has never synced. */
@Serializable
data class SyncTimes(val garmin: String? = null, val strava: String? = null, val jarvis: String? = null)

/**
 * A `sleipnir_chat` row. [role] is owner or jarvis, [source] app or telegram. An app message is "pending" while
 * Jarvis answers, then "ok" or "failed".
 */
@Serializable
data class ChatMsg(
    val id: Long,
    val role: String,
    val text: String,
    val source: String = "app",
    @SerialName("client_id") val clientId: String? = null,
    val status: String = "ok",
    @SerialName("created_at") val createdAt: String,
)
