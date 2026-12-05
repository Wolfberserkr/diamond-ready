# Huginn Trends (Update 2) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild the Trends screen so it answers four questions: what drags readiness down, habit
consistency, forecast accuracy and body trends. It gets a range switch, synced touch-and-drag,
zone-coloured readiness, Body Battery / weight / body-fat charts, a hit rate, a habit line and driver
cards. The app also gets the Health Connect body-fat read and the one-time history import.

**Architecture:**
- **Core (`:core`, pure Kotlin, unit-tested):** every number on the screen (slices, hit rate,
  streak, driver cards, readout text), the snapshot model, the repository merge and the
  weight-backfill decision.
- **Android (`:app`):**
  - the Supabase read of weigh-ins (`viking_docs`, owner RLS);
  - the Health Connect body-fat reader, permissions and backfill flag;
  - the Compose Trends screen.
- `:app` is verified by CI (`.github/workflows/android.yml`) and by the owner on the phone via the
  `preview` release.

**Tech Stack:**
- Kotlin, kotlinx.serialization (`HuginnJson`).
- supabase-kt 3.2.6.
- Health Connect connect-client 1.1.0.
- Compose BOM 2025.09.00.
- DataStore preferences.
- `./gradlew :core:test`.

**Spec:** `docs/superpowers/specs/2026-12-05-huginn-motion-and-trends-design.md`: the "Trends
(Update 2)" section and the "Amendment".

## Global Constraints

- No new dependencies. No server (SoloLeveling) changes. No widget changes.
- Zones: Low < 50, Moderate 50–74, Ready ≥ 75 (`Band.MODERATE_MIN`, `Band.READY_MIN`). Palette from
  `ui/theme/Color.kt` only.
- **Fetch.** Always fetch **90** days (`fetchSnapshot(days = 90)` is the default). The range switch
  only slices what's shown: `7D · 30D · 90D`, default `30D`, remembered between visits.
- **Hit rate.** Mean absolute miss, rounded, plus the share within ±5 points. With fewer than **3**
  pairs: `Forecast: not enough days yet`. Copy: `Forecast: off by 6 on average · 60% within 5 points`.
- **Habit line.**
  - A day counts toward the streak when **≥ 80%** of its items are done.
  - The streak counts back from yesterday. Today joins once it qualifies.
  - `% done` = ticked items ÷ all items over the range.
  - Copy: `Checklist: 5-day streak · 82% done in this range`.
- **Driver cards.**
  - Always computed from all fetched days, never the range.
  - Shown only with **≥ 5 days per group** and means **≥ 5 points** apart. Max **3**, biggest
    difference first.
  - If none qualify: `No clear pattern yet — needs more days.`
- **Forecast rings** are hidden at 90D. **Gaps** stay gaps.
- **Weight and body fat:** points on their dates, joined when there are 2 or more. The latest value is
  on the right. Empty-range copy: `No weigh-ins in this range` / `No body-fat readings in this range`.
- **Body fat** is read on the phone from Health Connect (`BodyFatRecord`, 90-day window) and kept in
  the cached snapshot. A failed or denied read keeps the previous values.
- **History import:** once Health Connect history is granted, the next weight sync reads back **400**
  days once (server `maxPastDays`), then returns to "since the last sync".
- **Motion from Update 1 stays:** lines draw in via `rememberEntrance` (`ui/motion/Motion.kt`).

## Review Focus

1. **Old cached snapshot on disk** (no `weighIns` / `bodyFat` keys) after the update. It must decode,
   with empty lists, not crash. Owned by Task 2 (test `oldCacheWithoutBodyFieldsDecodes`).
2. **Body-fat read denied in the hourly background worker.** The chart keeps its last values and
   doesn't go blank. Owned by Task 2 (test `failedBodyFatReadKeepsPrevious`).
3. **Several weigh-ins on one day, or two body-fat readings on one day.** One value per day: the
   latest that day. Owned by Task 1 (test `latestReadingPerDayWins`).
4. **A range longer than the data** (90D with 83 days), or a day missing from history. No crash, and
   ranges are counted in rows. Owned by Task 1 (test `sliceShorterThanRangeReturnsAll`).
5. **Dragging a finger on a chart inside the scrolling list.** The page must not scroll mid-drag, and
   a plain vertical swipe still scrolls. Owned by Task 4. It can't be unit-tested; the final review
   checks it deliberately.

---

### Task 1: Core: trends numbers

**Files:**
- Modify: `core/src/main/kotlin/com/wolfberserkr/huginn/core/ui/TrendsMapping.kt`
- Create: `core/src/main/kotlin/com/wolfberserkr/huginn/core/ui/TrendsInsights.kt`
- Test: `core/src/test/kotlin/com/wolfberserkr/huginn/core/ui/TrendsMappingTest.kt` (extend)
- Test: `core/src/test/kotlin/com/wolfberserkr/huginn/core/ui/TrendsInsightsTest.kt`

**Interfaces:**
- Consumes: `DayRow` (`localDate`, `readiness`, `forecast`, `checklist`, `metrics.{hrv,rhr,sleepH,bodyBattery}`),
  `WeighIn(date, kg)`, and `BodyFatPoint(date, pct)` from Task 2. Task 1 creates `BodyFatPoint` in
  `core/data/Models.kt` as `@Serializable data class BodyFatPoint(val date: String, val pct: Double)`
  if Task 2 hasn't yet.
- Produces:
  - `TrendPoint` gains `bodyBattery: Double? = null`, `weightKg: Double? = null`,
    `bodyFatPct: Double? = null`.
  - `fun trendPoints(history: List<DayRow>, weighIns: List<WeighIn> = emptyList(), bodyFat: List<BodyFatPoint> = emptyList()): List<TrendPoint>`
    returns points oldest first, one per history row. Weight and fat are the latest reading on that
    `date`; the list order counts, so the last one wins.
  - `enum class TrendRange(val days: Int, val label: String) { D7(7, "7D"), D30(30, "30D"), D90(90, "90D") }`
    with `val showRings: Boolean get() = this != D90`.
  - `fun List<TrendPoint>.inRange(range: TrendRange): List<TrendPoint>` returns `takeLast(range.days)`.
  - `data class HitRate(val meanMiss: Int, val within5Pct: Int, val pairs: Int)`
  - `fun hitRate(points: List<TrendPoint>): HitRate?` returns null when there are fewer than 3 pairs.
  - `fun hitRateText(h: HitRate?): String`
  - `data class HabitLine(val streak: Int, val pctDone: Int?)`
  - `fun habitLine(history: List<DayRow>, range: TrendRange): HabitLine`. `history` is newest first,
    and its first row is today.
  - `fun habitText(h: HabitLine): String`: `Checklist: 5-day streak · 82% done in this range`. With
    `pctDone` null: `Checklist: no items in this range`.
  - `fun driverCards(points: List<TrendPoint>): List<String>`
  - `const val NO_DRIVERS = "No clear pattern yet — needs more days."`
  - `fun readout(p: TrendPoint): String`, e.g.
    `Tue 2 Dec · Readiness 58 (fcst 61) · HRV 27 · Sleep 6.8h · RHR 62 · BB 54 · 97.1 kg · 24.3%`.
    It leaves out null parts. The date is formatted `EEE d MMM` in English.

Driver-card rules (the algorithm the signature leaves open):

| Factor | Groups compared | Copy (n = rounded mean readiness; the median shown rounded) |
|---|---|---|
| Sleep | `sleepH < 6` vs `sleepH ≥ 7` | `After 7h+ sleep your readiness averages {hi}. Under 6h: {lo}.` |
| HRV | `hrv < median` vs `hrv ≥ median` | `When HRV is below your usual ({median}), readiness averages {below} vs {rest}.` |
| Resting HR | `rhr > median` vs `rhr ≤ median` | `When resting HR is above your usual ({median}), readiness averages {above} vs {rest}.` |
| Body Battery | `bb < median` vs `bb ≥ median` | `When Body Battery is below your usual ({median}), readiness averages {below} vs {rest}.` |

- Only days with both the factor and readiness count.
- Medians are over those days.
- Show a card only when both groups have ≥ 5 days and `|mean1 − mean2| ≥ 5`.
- Sort by that difference, descending, and take 3.

- [ ] **Step 1: Write the failing tests.**
  - `TrendsMappingTest`:
    - `bodyFieldsMapped`: bodyBattery from metrics.
    - `latestReadingPerDayWins`: two weigh-ins on the same date give the later one in the list. The
      same for body fat.
    - `weighInOnDayWithoutRowIgnored`
  - `TrendsInsightsTest`:
    - `sliceShorterThanRangeReturnsAll`: 5 points at D30 give 5.
    - `sliceTakesNewest`
    - `ringsHiddenAt90`
    - `hitRateNeedsThreePairs`: 2 pairs give null, and the text `Forecast: not enough days yet`.
    - `hitRateMeanAndWithin5`: misses 2, 6, 10, 1 give meanMiss 5 (4.75 rounded) and within5Pct 50.
      Text: `Forecast: off by 5 on average · 50% within 5 points`.
    - `streakCountsBackFromYesterday`: today 50%, yesterday 100%, 2 days ago 80%, 3 days ago 60%
      give streak 2.
    - `todayJoinsStreakOnceQualified`: today 100% plus the above gives 3.
    - `emptyChecklistBreaksStreak`
    - `pctDoneOverRange`: D7 counts only the newest 7 rows. Items 10 of 12 give 83.
    - `habitTextNoItems`
    - `sleepCard`: 5 days at < 6 h with readiness 50 and 5 days at ≥ 7 h with readiness 70 give
      `After 7h+ sleep your readiness averages 70. Under 6h: 50.`
    - `noCardBelowFiveDays`
    - `noCardBelowFivePoints`
    - `maxThreeSortedByGap`
    - `hrvCardUsesMedian`
    - `readoutSkipsNulls`: `Tue 2 Dec · Readiness 58 · HRV 27` when the others are null.
    - `readoutFull`: matches the example above.
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew :core:test --tests '*Trends*'`
  - Expected: compile failure, unresolved `TrendRange`, `hitRate`, etc.
- [ ] **Step 3: Implement.** Use `kotlin.math.roundToInt` for every rounding, and
  `Locale.ENGLISH` for the readout date.
- [ ] **Step 4: Run and see them pass.**
  - Run: `./gradlew :core:test`
  - Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit.** Message: `feat(core): trends ranges, hit rate, habit line, driver cards, readout`.

### Task 2: Core: snapshot body fields, body-fat merge, weight history backfill

**Files:**
- Modify: `core/src/main/kotlin/com/wolfberserkr/huginn/core/data/Models.kt` (`Snapshot`,
  `BodyFatPoint`)
- Modify: `core/src/main/kotlin/com/wolfberserkr/huginn/core/data/HuginnApi.kt` (`fetchSnapshot`
  default `days = 90`)
- Modify: `core/src/main/kotlin/com/wolfberserkr/huginn/core/data/Repository.kt`
- Modify: `core/src/main/kotlin/com/wolfberserkr/huginn/core/health/WeighInMapping.kt`
- Tests: `ModelsTest.kt`, `RepositoryTest.kt` and `SyncWeightsTest.kt` (extend)

**Interfaces:**
- Produces:
  - `Snapshot(today, stats, history, fetchedAt, weighIns: List<WeighIn> = emptyList(), bodyFat: List<BodyFatPoint> = emptyList())`
  - `@Serializable data class BodyFatPoint(val date: String, val pct: Double)`
  - `fun interface BodyFatSource { suspend fun read(): List<BodyFatPoint>? }`, where null means
    unavailable.
  - `Repository(api, store, bodyFat: BodyFatSource? = null, clock)`. The `bodyFat` param goes before
    `clock`, so the existing trailing-lambda call sites still compile.
  - `refresh()` sets `bodyFat` to the read result. When the read returns null or throws (not a
    cancellation), it keeps the previous snapshot's `bodyFat` (in memory, else the cached one).
  - `const val HISTORY_BACKFILL_DAYS = 400L`
  - `interface BackfillFlag { suspend fun done(): Boolean; suspend fun markDone() }`
  - `syncWeights(status, reader, api, lastSync, historyGranted: Boolean = false, backfill: BackfillFlag? = null)`.
    - When `historyGranted && backfill != null && !backfill.done()`, it reads with
      `since = now − 400 days`. That uses a `now: () -> Instant = Instant::now` param, last.
    - It uploads everything read, ignoring `lastSync`, then calls `markDone()`, even when nothing
      was new.
    - `lastSync` advances to the newest record time read, when there were records.
    - Otherwise its behaviour is unchanged.

- [ ] **Step 1: Write the failing tests.**
  - `oldCacheWithoutBodyFieldsDecodes`: decoding a snapshot JSON without `weighIns` / `bodyFat`
    gives empty lists.
  - `bodyFatRoundTrips`
  - `refreshStoresBodyFat`
  - `failedBodyFatReadKeepsPrevious`: the source returns null after a good read, and the previous
    list stays.
  - `throwingBodyFatReadKeepsPrevious`
  - `noSourceGivesEmpty`
  - `backfillReadsFourHundredDaysOnce`: the reader gets `since = now − 400d`, all records are
    uploaded including ones before `lastSync`, `markDone` is called, and a second call reads from
    `lastSync`.
  - `backfillNeedsHistoryGrant`
  - `backfillMarkedDoneWhenNothingNew`
  - `fetchDefaultIsNinetyDays`: a fake API records the `days` argument the repository uses.
- [ ] **Step 2: Run and see them fail.**
  - Run: `./gradlew :core:test --tests '*ModelsTest' --tests '*RepositoryTest' --tests '*SyncWeightsTest'`
  - Expected: compile failure.
- [ ] **Step 3: Implement.** Update every `Repository(...)` and `syncWeights(...)` call site in
  `:app` so it compiles: `AppGraph.kt`, and `HealthConnectWeightSync.sync`, which is wired in
  Task 3.
- [ ] **Step 4: Run and see them pass.**
  - Run: `./gradlew :core:test`
  - Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit.** Message: `feat(core): snapshot weigh-ins and body fat, weight history backfill`.

### Task 3: App: weigh-ins read, Health Connect body fat, permissions, backfill flag

**Files:**
- Modify: `app/src/main/java/com/wolfberserkr/huginn/data/SupabaseHuginnApi.kt` (`fetchSnapshot`
  also reads weigh-ins)
- Modify: `app/src/main/java/com/wolfberserkr/huginn/health/HealthPermission.kt` (`BODY_FAT`,
  `HISTORY`)
- Modify: `app/src/main/java/com/wolfberserkr/huginn/health/HealthConnectWeightSync.kt` (permissions,
  backfill, body-fat reader)
- Modify: `app/src/main/AndroidManifest.xml` (add
  `android.permission.health.READ_BODY_FAT` and
  `android.permission.health.READ_HEALTH_DATA_HISTORY`)
- Modify: `app/src/main/java/com/wolfberserkr/huginn/AppGraph.kt` (pass the body-fat source to
  `Repository`)

**Interfaces:**
- Consumes: Task 2's `BodyFatSource`, `BackfillFlag`, `syncWeights(..., historyGranted, backfill)`
  and `Snapshot.weighIns`.
- Produces:
  - `HealthPermissions.BODY_FAT = HealthPermission.getReadPermission(BodyFatRecord::class)`
  - `HealthPermissions.HISTORY = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY`
  - `HealthConnectWeightSync.permissionsToRequest()` returns WEIGHT + BODY_FAT, plus BACKGROUND
    where `FEATURE_READ_HEALTH_DATA_IN_BACKGROUND` is available, plus HISTORY where
    `FEATURE_READ_HEALTH_DATA_HISTORY` is available.
  - `suspend fun HealthConnectWeightSync.bodyFatAllowed(): Boolean`
  - `HealthConnectWeightSync` implements `BodyFatSource`.
    - `read()` reads `BodyFatRecord` from now − 90 days to now, paged like the weight reader.
    - It maps each record to `BodyFatPoint(Aruba local date, pct to 0.1)`.
    - It returns null when Health Connect is unavailable or BODY_FAT isn't granted, or on a
      `SecurityException`.

Steps:
- [ ] **Step 1: Read weigh-ins in `fetchSnapshot`.**
  - Read `client.from("viking_docs").select(Columns.list("doc_id", "data"))`, filtered with
    `eq("coll", "weights")` and `gte("doc_id", <oldest fetched day's localDate>)`, ordered by
    `doc_id`.
  - Decode each `data` to `WeighIn` (`HuginnJson`, ignore unknown keys).
  - RLS already limits rows to the owner.
  - A failed weigh-in read must not fail the snapshot: catch it (rethrow cancellation) and use an
    empty list.
- [ ] **Step 2: Health Connect.**
  - Add the two permissions, the manifest entries, the body-fat reader and `bodyFatAllowed()`.
  - Add a DataStore-backed `BackfillFlag` (key `history_backfill_done`) in the existing
    `huginn_health_sync` store.
  - `sync()` passes `historyGranted = HISTORY in granted` and the flag.
- [ ] **Step 3: Wire it.** `AppGraph` builds `Repository(api, DataStoreSnapshotStore(context), weightSync) { … }`.
  The weight sync must be constructed before the repository.
- [ ] **Step 4: CI green.** Commit message: `feat(app): read weigh-ins and Health Connect body fat; history permission and backfill`.

### Task 4: App: the Trends screen

**Files:**
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/trends/TrendsScreen.kt`. Split it if it grows
  past ~300 lines: `TrendCharts.kt` for the drawing, `TrendsScreen.kt` for layout.
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/trends/TrendRangeStore.kt` (DataStore
  `huginn_ui`, key `trend_range`, default `D30`)

**Interfaces:**
- Consumes: everything Task 1 produces; `Snapshot.weighIns` / `bodyFat`;
  `AppGraph.weightSync.bodyFatAllowed()` / `permissionsToRequest()`; `HealthPermissions.requestContract()`;
  `rememberEntrance`.

Layout, top to bottom:
1. Range switch (three text buttons; the selected one in `Amber`).
2. Readout strip (`labelMedium`, may wrap). At rest it shows `"<n> DAYS"`; while dragging,
   `readout(points[i])`.
3. Readiness chart.
4. Hit-rate line.
5. Driver cards (each a dark `Color(0xFF1A1A1A)` rounded box, `bodyLarge`), or `NO_DRIVERS` in
   `Muted`.
6. Sparklines, in order:
   - HRV `%.0f`
   - SLEEP (h) `%.1f`
   - RESTING HR `%.0f`
   - BODY BATTERY `%.0f`
   - WEIGHT (kg) `%.1f`
   - BODY FAT (%) `%.1f`
7. Habit line.

Steps:
- [ ] **Step 1: Range state.** `TrendRangeStore` exposes `Flow<TrendRange>` and `suspend fun save(TrendRange)`.
  The screen collects it, and the points come from `points.inRange(range)`.
- [ ] **Step 2: Synced scrub.**
  - Keep one `var scrub by remember { mutableStateOf<Int?>(null) }` at screen level.
  - Each chart Canvas gets `Modifier.pointerInput(n) { detectDragGesturesAfterLongPress(onDragStart = { set(it.x) }, onDrag = { c, _ -> set(c.position.x) }, onDragEnd = { scrub = null }, onDragCancel = { scrub = null }) }`.
    The index is the nearest day from x, using that chart's own `x(i)` mapping.
  - Long-press-then-drag means a plain vertical swipe still scrolls the list (Review Focus 5).
  - Every chart draws a 1 dp `OnDark` alpha 0.5 vertical hairline at `scrub`.
- [ ] **Step 3: Readiness line by zone.**
  - Replace the solid `Amber` stroke with a `Brush.verticalGradient` that has hard stops at the y of
    75 and 50. Each band's colour is repeated at both edges of its band:
    `Band.READY.color()` above 75, `Band.MODERATE.color()` between, `Band.LOW.color()` below.
  - Rings are drawn only when `range.showRings`.
- [ ] **Step 4: Dated series.**
  - Weight and body fat use a `drawConnected` variant that joins all non-null points, ignoring
    gaps. A single point is drawn as a dot.
  - When the series is empty in range, show the empty copy in `Muted` instead of the Canvas.
  - If `bodyFatAllowed()` is false (checked in a `LaunchedEffect`), the body-fat block shows an
    `OutlinedButton("Allow body fat")`. It launches the permission request with
    `permissionsToRequest()`, then triggers `vm.refresh()`.
- [ ] **Step 5: Text rows.**
  - `hitRateText(hitRate(pointsInRange))`.
  - `driverCards(allPoints)`, using **all** fetched points, not the range.
  - `habitText(habitLine(history, range))`.
- [ ] **Step 6: CI green, ship.**
  - Commit message: `feat(app): trends range switch, synced scrub, zone line, body charts, insights`.
  - Then send the owner the preview link.
