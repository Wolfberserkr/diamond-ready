# Sleipnir Step 2: Core Models and Logic Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give `:core` the Sleipnir models, the snapshot reads, and the pure logic that screens in steps 3–9 call:
zone blocks, collapsed steps, the live step cursor, the form label, units, and polyline decoding.

**Architecture:**
- New models live in `core/.../data/SleipnirModels.kt`, and new `Snapshot` fields follow the null-means-not-loaded
  rule.
- Pure functions live in `core/.../sleipnir/`.
- The supabase-kt reads go in `app/.../data/SupabaseHuginnApi.kt`, the one `:app` file this step touches.

**Tech Stack:** Kotlin JVM, kotlinx.serialization, kotlin.test (`./gradlew :core:test`).

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (the "State" and "Units" sections, and the backend
table shapes).

Paths below shorten `core/src/main/kotlin/com/wolfberserkr/huginn/core` to `core/...`, the matching test root to
`test/...`, and `app/src/main/java/com/wolfberserkr/huginn` to `app/...`.

## Global Constraints

- Table columns are snake_case with `@SerialName`; jsonb contents are camelCase. Decode with `HuginnJson`.
- Every new `Snapshot` field is nullable with default `null`. An older cache must still decode.
- On refresh, a null fetched value keeps the previous one (as `ride` and `insights` do).
- Units: `1 km = 0.621371 mi`. Distance has 1 decimal. Elevation is always in metres.
- Form label: `> 5` fresh, `−30..5` productive, `< −30` overreaching. Use a U+2212 minus in text.
- No emoji in any text produced here (check with `isEmoji` from `core/sleep`).
- Times are shown in `America/Aruba`, whatever the device zone.

## Review Focus

1. **Old cache:** a snapshot JSON saved by the current release (no `week`/`rides`/`load`/`prefs`/`sync`) decodes,
   with all five null. Test in Task 1.
2. **Elapsed past the end of the workout:** `stepCursor` reports `done` with no next step, never an index out of
   range. Test in Task 3.
3. **A workout with no steps** (gym or rest) gives empty blocks and rows and a null cursor. Test in Task 3.
4. **A malformed polyline** (truncated string) decodes the points before the break and doesn't throw. Test in
   Task 4.
5. **The prefs row is missing** (the owner never changed a setting): `prefs` is `SleipnirPrefs()` with defaults, not
   null, once loaded. Test in Task 2.

---

### Task 1: Models and Snapshot fields

**Files:**
- Create: `core/.../data/SleipnirModels.kt`
- Modify: `core/.../data/Models.kt` (`Snapshot` fields; `DayMetrics` gains `deepMin`, `remMin`, `lightMin`,
  `awakeMin: Double? = null` and `sleepStart`, `sleepEnd: String? = null`)
- Test: `test/.../data/SleipnirModelsTest.kt`

**Interfaces (produces):**
```kotlin
@Serializable data class PlanStep(val name: String, val sec: Int, val zone: Int, val lo: Int? = null, val hi: Int? = null,
    val kind: String, val rep: Int? = null, val reps: Int? = null)
@Serializable data class PlanExercise(val name: String, val sets: Int, val reps: Int, val kg: Double? = null, val note: String = "")
@Serializable data class PlanMoved(val from: String, val reason: String)
@Serializable data class PhaseRef(val key: String, val name: String, val weeks: Int)
@Serializable data class PlanPhase(val key: String, val name: String, val week: Int, val weeks: Int, val phases: List<PhaseRef> = emptyList())
@Serializable data class PlanDone(val rideId: String? = null, val workout: String? = null)
@Serializable data class PlanDayData(val kind: String, val title: String, val subtitle: String = "", val minutes: Int = 0,
    val code: String? = null, val moved: PlanMoved? = null, val steps: List<PlanStep> = emptyList(),
    val exercises: List<PlanExercise> = emptyList(), val estLoad: Int = 0, val onWatch: Boolean = false,
    val done: PlanDone? = null, val phase: PlanPhase? = null)
@Serializable data class PlanDayRow(@SerialName("local_date") val localDate: String, val data: PlanDayData)

@Serializable data class Segment(val id: String, val name: String, val distanceM: Double, val elapsedS: Int,
    val prRank: Int? = null, val komRank: Int? = null, val deltaS: Int? = null)
@Serializable data class RideDetail(val title: String, val startedAt: String? = null, val distanceM: Double? = null,
    val movingS: Int? = null, val elevGainM: Double? = null, val avgHr: Int? = null, val maxHr: Int? = null,
    val load: Double? = null, val te: Double? = null, val zoneS: List<Int> = emptyList(), val polyline: String? = null,
    val elevProfile: List<Double> = emptyList(), val segments: List<Segment> = emptyList(),
    val bestSegmentIdx: Int? = null, val jarvisNote: String = "", val stravaUrl: String? = null)
@Serializable data class RideDetailRow(@SerialName("ride_id") val rideId: String, @SerialName("local_date") val localDate: String,
    val detail: RideDetail, @SerialName("updated_at") val updatedAt: String)

@Serializable data class DailyLoadRow(@SerialName("local_date") val localDate: String, @SerialName("ride_load") val rideLoad: Double,
    @SerialName("gym_load") val gymLoad: Double, val load: Double, val ctl: Double, val atl: Double, val form: Double)

@Serializable data class SleipnirPrefs(@SerialName("jarvis_may_adjust") val jarvisMayAdjust: Boolean = true,
    @SerialName("mirror_telegram") val mirrorTelegram: Boolean = true, val units: String = "km")

/** Newest ingest times (ISO instants); null when that source has never synced. */
@Serializable data class SyncTimes(val garmin: String? = null, val strava: String? = null, val jarvis: String? = null)

@Serializable data class ChatMsg(val id: Long, val role: String, val text: String, val source: String = "app",
    @SerialName("client_id") val clientId: String? = null, val status: String = "ok", @SerialName("created_at") val createdAt: String)
```
`Snapshot` gains: `week: List<PlanDayRow>? = null`, `rides: List<RideDetailRow>? = null`,
`load: List<DailyLoadRow>? = null`, `prefs: SleipnirPrefs? = null`, `sync: SyncTimes? = null`.

- [ ] **Step 1: Write the failing tests:**
  - **Review focus 1:** the current `huginn_day.json`-based cached snapshot decodes, with the five fields null;
  - a `sleipnir_plan` row JSON with an H1 day decodes, with 10 steps and `steps[1].rep == 1`;
  - a `sleipnir_rides` row decodes, with extra unknown keys ignored;
  - a `life_health`-style `metrics` with `deepMin` decodes into `DayMetrics.deepMin`.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*SleipnirModelsTest'`. Expected: FAIL (unresolved
  references).
- [ ] **Step 3: Implement** the models.
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): Sleipnir models in the snapshot`.

### Task 2: API surface, repository and Supabase reads

**Files:**
- Modify:
  - `core/.../data/HuginnApi.kt`;
  - `core/.../data/Repository.kt`;
  - `app/.../data/SupabaseHuginnApi.kt`;
  - the four test fakes (`RepositoryTest`, `RunRefreshTest`, `SyncWeightsTest`, `TodayControllerTest`) only if the
    defaults below don't cover them.
- Test: `test/.../data/RepositoryTest.kt`

**Interfaces (produces):**
```kotlin
@Serializable data class ChatExchange(val owner: ChatMsg, val jarvis: ChatMsg)
@Serializable data class PullResult(val fired: Boolean, val nextRunAt: String)

// HuginnApi additions, with default bodies that throw UnsupportedOperationException so existing fakes compile:
suspend fun chat(text: String, clientId: String): ChatExchange      // POST huginn {action:"chat"}
suspend fun chatSince(afterId: Long?, limit: Int = 50): List<ChatMsg> // sleipnir_chat, id > afterId, oldest first; newest `limit` when null
suspend fun savePrefs(prefs: SleipnirPrefs): SleipnirPrefs          // POST huginn {action:"prefs"}
suspend fun pull(): PullResult                                      // POST huginn {action:"pull"}
```
`fetchSnapshot` fills the new fields in `SupabaseHuginnApi`. Each read has its own try/catch and returns null on
failure, as `rideDays()` does:
- `week`: `sleipnir_plan` from the Monday of the Aruba week to +13 days, ascending;
- `rides`: `sleipnir_rides` with non-null `detail`, `local_date >= today − 30`, newest first, columns
  `ride_id, local_date, detail, updated_at`;
- `load`: `sleipnir_daily_load` for the last 60 days, ascending;
- `prefs`: the `sleipnir_prefs` row, else `SleipnirPrefs()`;
- `sync`:
  - `garmin` = max `life_health.updated_at`;
  - `strava` = max `sleipnir_rides.updated_at` where `raw ? 'stravaId'`;
  - `jarvis` = max `life_outbox.created_at` where `sent_at is not null`.

  Each is a one-row ordered select.

- [ ] **Step 1: Write the failing tests** in `RepositoryTest`:
  - a refresh whose fetch has `week = null` keeps the previous `week`, and the same for `rides`, `load`, `prefs` and
    `sync`;
  - **Review focus 5:** a fetch with `prefs = SleipnirPrefs()` stores the defaults.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*RepositoryTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** the interface additions, the `Repository.refresh` keep-previous for the five fields,
  and the reads and posts in `SupabaseHuginnApi`. `chat`/`savePrefs`/`pull` decode the function's JSON with
  `HuginnJson`.
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS. Push to check that CI's `:app:assembleDebug` compiles.
- [ ] **Step 5: Commit** `feat(data): read Sleipnir tables; chat, prefs and pull calls`.

### Task 3: Workout steps: blocks, collapsed rows and the live cursor

**Files:**
- Create: `core/.../sleipnir/Workout.kt`
- Test: `test/.../sleipnir/WorkoutTest.kt`

**Interfaces (produces):**
```kotlin
data class ZoneBlock(val minutes: Double, val zone: Int)
data class StepRow(val name: String, val duration: String, val target: String, val zone: Int)
data class StepCursor(val index: Int, val total: Int, val name: String, val zone: Int, val secLeft: Int,
    val progress: Float, val next: String?, val done: Boolean)

fun zoneBlocks(steps: List<PlanStep>): List<ZoneBlock>        // one block per step, in order
fun stepRows(steps: List<PlanStep>): List<StepRow>            // a repeat group collapses into one row
fun stepCursor(steps: List<PlanStep>, elapsedS: Int): StepCursor?
fun targetText(s: PlanStep): String                           // "Z4 · 151–167 bpm", or "Z2" when lo/hi are null
fun durationText(sec: Int): String                            // 900 -> "15′", 210 -> "3′30″", 30 -> "30″"
fun totalMinutes(steps: List<PlanStep>): Int
fun minutesInZone(steps: List<PlanStep>, zone: Int): Int
```
Collapsing:
- Consecutive steps that share `reps != null` and belong to one group (`rep` runs 1..reps) become one row.
- The row is named `"<first interval name> ×<reps>"`, with the duration `"<reps> × <interval> / <recovery>"` and the
  target of the interval step.
- Example: `"Climb ×4"`, `"4 × 3′ / 3′30″"`, `"Z4 · 151–167 bpm"`.

Cursor:
- `name` is `"<name> <rep> of <reps>"` when `rep` is set, else `name`.
- `next` is the following step's display name and duration (`"Easy 3′30″"`), or null on the last step.
- `progress` is the fraction of the current step done.

- [ ] **Step 1: Write the failing tests** with the H1 fixture (warm-up 900, 4 × (Climb 180 Z4 151–167, Easy 210
  Z2), cool-down 600):
  - `stepRows` gives 3 rows, the middle one `StepRow("Climb ×4", "4 × 3′ / 3′30″", "Z4 · 151–167 bpm", 4)`;
  - `zoneBlocks` gives 10 blocks, the first `ZoneBlock(15.0, 2)`;
  - `stepCursor(steps, 0)` gives index 0 with `secLeft` 900;
  - `stepCursor(steps, 1000)` gives "Climb 1 of 4" with `secLeft` 80 and next `"Easy 3′30″"`;
  - **Review focus 2:** `stepCursor(steps, 10_000)` gives `done == true`, `next == null`, `index == total - 1`;
  - **Review focus 3:** with empty steps, `stepRows` and `zoneBlocks` are empty and `stepCursor` is null;
  - `minutesInZone(steps, 4) == 12`, `totalMinutes(steps) == 51`.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*WorkoutTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** `Workout.kt`.
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): workout zone blocks, step rows and live cursor`.

### Task 4: Form, units and polyline

**Files:**
- Create: `core/.../sleipnir/Form.kt`, `core/.../sleipnir/Units.kt`, `core/.../sleipnir/Polyline.kt`
- Test: `test/.../sleipnir/FormTest.kt`, `test/.../sleipnir/UnitsTest.kt`, `test/.../sleipnir/PolylineTest.kt`

**Interfaces (produces):**
```kotlin
enum class FormLabel(val text: String) { FRESH("fresh"), PRODUCTIVE("productive"), OVERREACHING("overreaching") }
fun formLabel(form: Double): FormLabel
fun signed(v: Double): String                         // -13.2 -> "−13", 4.6 -> "+5", 0.0 -> "0"

enum class Units { KM, MI; companion object { fun of(wire: String?): Units } }  // unknown/null -> KM
fun distanceText(meters: Double, u: Units): String    // 34200.0, KM -> "34.2"; MI -> "21.3"
fun unitLabel(u: Units): String                       // "km" / "mi"
fun speedText(kmh: Double, u: Units): String          // 15.5, MI -> "9.6"

data class LatLng(val lat: Double, val lng: Double)
fun decodePolyline(encoded: String): List<LatLng>     // Google encoded polyline, precision 5
```

- [ ] **Step 1: Write the failing tests:**
  - `formLabel(6.0) == FRESH`, `formLabel(5.0) == PRODUCTIVE`, `formLabel(-30.0) == PRODUCTIVE`,
    `formLabel(-30.1) == OVERREACHING`;
  - `signed(-13.2) == "−13"`;
  - `distanceText(34200.0, MI) == "21.3"`;
  - `Units.of("mi") == MI` and `Units.of(null) == KM`;
  - `decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")` gives the three points of Google's documented example
    (38.5,−120.2), (40.7,−120.95), (43.252,−126.453);
  - **Review focus 4:** the same string cut after 10 characters gives the first point and doesn't throw.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): form label, units and polyline decoding`. Push, check that CI is green, and
  open the PR.
