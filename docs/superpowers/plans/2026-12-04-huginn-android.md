# Huginn Android App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A native Android app with a resizable home-screen widget that shows readiness, tomorrow's forecast, six character stats and a tappable daily checklist, reading what the Huginn backend computes, and feeding Arboleaf weigh-ins from Health Connect.

**Architecture:** Single-module Kotlin app. A thin data layer talks to Supabase (auth, Postgrest reads of `huginn_*`, the `huginn` edge function for every write). Compose screens and a Glance widget render one cached `Snapshot`. WorkManager refreshes it hourly, raises local notifications for new events, and uploads new weigh-ins. Pure logic sits in plain Kotlin classes with JVM unit tests.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Jetpack Glance, WorkManager, Health Connect client, supabase-kt (auth, postgrest, functions) on Ktor OkHttp, kotlinx.serialization, DataStore. Use the latest stable versions at build time; record them in `gradle/libs.versions.toml`.

**Repo:** `Wolfberserkr/diamond-ready`, branch `claude/serene-archimedes-xmijhj`.

**Spec:** `docs/superpowers/specs/2026-12-04-huginn-design.md`

**Depends on:** `docs/superpowers/plans/2026-12-04-huginn-backend.md`, deployed (tables `huginn_days`, `huginn_stats`, `huginn_events`; function `huginn` with actions `compute`, `tick`, `weights`). Tasks 1–2 can start before it is live.

## Global Constraints

- Application id `com.wolfberserkr.huginn`, app name "Huginn" (working name). `minSdk 28` (Health Connect), target the latest stable SDK.
- Supabase project URL `https://npqpzzarohlvexqpqurg.supabase.co`; the publishable anon key is public by design and goes in `BuildConfig` from `gradle.properties` (`huginn.supabaseAnonKey`). No service-role key ever in the app.
- Sign-in: email + password (`signInWithPassword`), the owner's existing THE SYSTEM account. Session persisted and auto-refreshed.
- The app never writes tables directly. All writes go through `POST /functions/v1/huginn` (`tick`, `weights`, `compute`).
- All dates are computed in `America/Aruba` (from the server's `today`), never the phone's timezone.
- Style: true black `#000000` background, amber `#FFB000` primary, red `#E5322D` low, green `#3DDC84` ready, amber for moderate; Barlow Condensed (OFL, bundled in `res/font`) for numerals and headings; zone bars for scores. No Garmin names, logos, screens or watch-face layouts.
- Bands: Ready ≥ 75, Moderate 50–74, Low < 50 (as the server sends them; the app does not recompute).
- Phone notifications are local only (no Firebase).
- Stat labels: STR Strength, END Endurance, REC Recovery, DIS Discipline, PHY Physique, ORD Order; overall level `LVL`.

## Review Focus

1. **No network:** the app and widget show the last cached snapshot with "as of HH:MM" and never crash or go blank. Test in Task 2.
2. **Expired or revoked session:** if refresh fails, the widget shows "Sign in" and tapping it opens the login screen; no crash loop in the worker. Test in Task 6.
3. **Health Connect missing or permission denied:** the weigh-in item falls back to typing the weight; nothing else breaks. Test in Task 7.
4. **Double tap on a checklist item:** while a tick is in flight, further taps on that item are ignored; final state matches the server. Test in Task 3.
5. **Phone in another timezone:** dates and "today" follow the server's `today` (Aruba), not the phone clock. Test in Task 2.

---

### Task 1: Project, theme and CI build

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle wrapper (`gradlew`, `gradle/wrapper/*`), `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/wolfberserkr/huginn/MainActivity.kt`, `app/src/main/java/com/wolfberserkr/huginn/ui/theme/{Color.kt,Type.kt,Theme.kt,Bands.kt}`, `app/src/main/res/font/barlow_condensed_{medium,bold}.ttf`, `.github/workflows/android.yml`, `.gitignore`, `README.md`
- Test: `app/src/test/java/com/wolfberserkr/huginn/ui/theme/BandsTest.kt`

**Interfaces:**
- Produces: `enum class Band { READY, MODERATE, LOW; companion object { fun parse(s: String?): Band? } }` and `fun Band.color(): Color` in `Bands.kt`; `HuginnTheme { }` composable.

- [ ] **Step 1: Write the failing test** `BandsTest`: `Band.parse("ready") == Band.READY`, `Band.parse("moderate") == Band.MODERATE`, `Band.parse("low") == Band.LOW`, `Band.parse(null) == null`, `Band.parse("x") == null`; `Band.LOW.color() == Color(0xFFE5322D)`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL (unresolved `Band`).
- [ ] **Step 3: Implement** the project skeleton, theme and `Bands.kt`; `MainActivity` shows a black screen with "Huginn" in Barlow Condensed.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: tests pass, `app/build/outputs/apk/debug/app-debug.apk` exists. If the Android SDK can't be installed in the session, the CI run in Step 5 is the check.
- [ ] **Step 5: Add** `.github/workflows/android.yml`: on push to any branch and `workflow_dispatch`: checkout, `actions/setup-java` (temurin 21), `gradle/actions/setup-gradle`, `./gradlew testDebugUnitTest assembleRelease`, signed with repo secrets `HUGINN_KEYSTORE_BASE64`, `HUGINN_KEYSTORE_PASSWORD`, `HUGINN_KEY_ALIAS`, `HUGINN_KEY_PASSWORD` when set (debug-signed otherwise, as THE SYSTEM's workflow does); upload the APK as artifact `huginn-apk`; on `main` refresh the GitHub release `android-latest` with the APK. README: how to install from that release and how to set the signing secrets.
- [ ] **Step 6: Commit and push**; confirm the workflow run is green with `gh api repos/Wolfberserkr/diamond-ready/actions/runs?branch=claude/serene-archimedes-xmijhj&per_page=1`. Expected: `conclusion: success`.

### Task 2: Data layer and snapshot cache

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/data/{Models.kt,HuginnApi.kt,SupabaseHuginnApi.kt,SnapshotStore.kt,Repository.kt}`
- Test: `app/src/test/java/com/wolfberserkr/huginn/data/{ModelsTest.kt,RepositoryTest.kt}`, fixture `app/src/test/resources/huginn_day.json` (a `huginn_days` row with readiness, forecast and a checklist of each group)

**Interfaces:**
- Produces (`Models.kt`, `@Serializable`, field names as the backend's JSON):
  ```kotlin
  data class Readiness(val score: Int, val band: String, val why: List<String>, val calibrating: Boolean)
  data class Forecast(val forDate: String, val score: Int, val band: String, val why: String)
  data class ChecklistItem(val id: String, val group: String, val label: String, val done: Boolean, val auto: Boolean, val tappable: Boolean)
  data class DayMetrics(val hrv: Int? = null, val rhr: Int? = null, val sleepH: Double? = null, val bodyBattery: Int? = null)
  data class DayRow(val localDate: String, val readiness: Readiness?, val forecast: Forecast?, val checklist: List<ChecklistItem>, val metrics: DayMetrics?)
  data class StatRow(val stat: String, val xp: Double, val level: Int, val lastXpDate: String?, val fading: Boolean, val nextLevelEta: String?)
  data class EventRow(val id: String, val kind: String, val stat: String, val localDate: String, val payload: JsonObject, val createdAt: String)
  data class Snapshot(val today: DayRow?, val stats: List<StatRow>, val history: List<DayRow>, val fetchedAt: Long)
  ```
  (`localDate`/`lastXpDate`/`createdAt` map from snake_case columns via `@SerialName`.)
- Produces (`HuginnApi.kt`):
  ```kotlin
  interface HuginnApi {
    suspend fun signIn(email: String, password: String)
    suspend fun isSignedIn(): Boolean
    suspend fun fetchSnapshot(days: Int = 30): Snapshot          // latest `days` huginn_days rows + huginn_stats
    suspend fun eventsSince(createdAfter: String?): List<EventRow>
    suspend fun tick(itemId: String, done: Boolean): DayRow      // POST huginn {action:'tick'}
    suspend fun uploadWeights(weighIns: List<WeighIn>): Int      // POST huginn {action:'weights'}
    suspend fun compute()                                        // POST huginn {action:'compute'}
  }
  @Serializable data class WeighIn(val date: String, val kg: Double)
  ```
  `SupabaseHuginnApi` implements it with supabase-kt. "Today" is the newest `huginn_days` row, the server's wake-to-wake day.
- Produces (`SnapshotStore.kt`): `interface SnapshotStore { suspend fun load(): Snapshot?; suspend fun save(s: Snapshot) }`, DataStore-backed JSON.
- Produces (`Repository.kt`): `class Repository(api: HuginnApi, store: SnapshotStore, clock: () -> Long)` with `val snapshot: StateFlow<Snapshot?>`, `suspend fun refresh(): Result<Snapshot>` (on failure keeps and returns the cached one as `Result.failure` while `snapshot` still holds the cache), `fun asOfLabel(s: Snapshot): String` (`"as of HH:MM"` in `America/Aruba`).

- [ ] **Step 1: Write the failing tests:**
  - `ModelsTest`: decoding `huginn_day.json` gives `readiness.score`, `forecast.forDate` and every checklist group as written in the fixture.
  - `RepositoryTest` with a fake `HuginnApi` and an in-memory store: refresh success saves and emits the snapshot; **review focus 1:** refresh failure after a success leaves `snapshot.value` equal to the cached one and `refresh()` returns failure; `asOfLabel` for `fetchedAt` = `2026-12-04T22:15:00Z` → `"as of 18:15"`.
  - **Review focus 5:** with the JVM default timezone set to `Europe/Amsterdam` in the test, `asOfLabel` still gives `"as of 18:15"`, and today's date is the fixture's `local_date`, not the phone's date.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(app): data layer and snapshot cache"`

### Task 3: Sign-in and Today screen

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/login/LoginScreen.kt`, `app/src/main/java/com/wolfberserkr/huginn/ui/today/{TodayScreen.kt,TodayViewModel.kt,ReadinessDial.kt}`, `app/src/main/java/com/wolfberserkr/huginn/ui/AppNav.kt`
- Modify: `MainActivity.kt` (navigation: login if signed out, else tabs Today / Stats / Trends)
- Test: `app/src/test/java/com/wolfberserkr/huginn/ui/today/TodayViewModelTest.kt`

**Interfaces:**
- Consumes: `Repository`, `HuginnApi`, `Band` (Tasks 1–2).
- Produces: `class TodayViewModel(repo: Repository, api: HuginnApi)` with `val state: StateFlow<TodayState>` and `fun onTick(itemId: String)`; `data class TodayState(val day: DayRow?, val asOf: String?, val pending: Set<String>, val error: String?)`.

Today screen, top to bottom: readiness dial (score, band color, "calibrating" tag), the `why` phrases, tomorrow's forecast (score, band, why), then the checklist grouped Training / Fuel / Weigh-in / Tasks. Auto items show a small "auto" marker; non-tappable items don't respond to taps; `weigh:*` opens the weight entry (Task 7). Pull to refresh calls `api.compute()` then `repo.refresh()`.

- [ ] **Step 1: Write the failing tests** with a fake API:
  - `onTick("fuel:water")` flips the item to done at once (optimistic) and adds it to `pending`; when the fake returns the server `DayRow`, state equals that row and `pending` is empty.
  - When the fake throws, the item returns to its previous state and `error` is set.
  - **Review focus 4:** calling `onTick("fuel:water")` twice before the fake completes results in exactly one API call.
  - `onTick` on an item with `tappable = false` makes no API call.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** login, Today screen, view model and navigation.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS and the APK builds.
- [ ] **Step 5: Commit** `git commit -m "feat(app): sign-in and Today screen"`

### Task 4: Stats and Trends screens

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/stats/{StatsScreen.kt,StatsMapping.kt}`, `app/src/main/java/com/wolfberserkr/huginn/ui/trends/{TrendsScreen.kt,TrendsMapping.kt}`
- Test: `app/src/test/java/com/wolfberserkr/huginn/ui/{StatsMappingTest.kt,TrendsMappingTest.kt}`

**Interfaces:**
- Consumes: `Snapshot`, `StatRow`, `DayRow` (Task 2).
- Produces:
  - `data class StatCard(val key: String, val label: String, val level: Int, val progress: Float, val fading: Boolean, val eta: String?)`; `fun statCards(stats: List<StatRow>, k: Int = 25): List<StatCard>` ordered STR, END, REC, DIS, PHY, ORD; `progress` = share of the way from `k·(L−1)·(L+2)` to `k·L·(L+3)`; `fun overall(stats: List<StatRow>): StatCard?` from the `all` row (k × 6).
  - `data class TrendPoint(val date: String, val readiness: Int?, val forecastForThisDay: Int?)`; `fun trendPoints(history: List<DayRow>): List<TrendPoint>`: each day's readiness paired with the forecast stored on the previous day's row.

- [ ] **Step 1: Write the failing tests:**
  - `statCards` with `str` xp 175, level 2 (k 25: level 2 starts at 100, level 3 at 250) → progress `0.5f`. Order is STR, END, REC, DIS, PHY, ORD even when input is shuffled; `eta "2026-12-13"` passes through.
  - `trendPoints` for rows 3 Dec (forecast for 4 Dec = 58) and 4 Dec (readiness 41) → point for 4 Dec `{readiness 41, forecastForThisDay 58}`; the first day has `forecastForThisDay = null`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the mappings and both screens (Stats: six cards with level, XP bar, fading tag, "next level ~13 Dec", overall LVL on top; Trends: 30-day readiness line with forecast dots, plus HRV, sleep and resting HR sparklines from each day's `metrics`; a missing value leaves a gap).
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(app): stats and trends screens"`

### Task 5: Resizable home-screen widget

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/widget/{HuginnWidget.kt,HuginnWidgetReceiver.kt,WidgetContent.kt,TickActionCallback.kt}`, `app/src/main/res/xml/huginn_widget_info.xml`
- Modify: `AndroidManifest.xml` (receiver)
- Test: `app/src/test/java/com/wolfberserkr/huginn/widget/WidgetContentTest.kt`

**Interfaces:**
- Consumes: `Snapshot`, `statCards`, `overall`, `HuginnApi.tick` (Tasks 2–4).
- Produces:
  - `enum class WidgetSize { SMALL, MEDIUM, LARGE }`; `fun sizeFor(widthDp: Int, heightDp: Int): WidgetSize`: LARGE if height ≥ 220, else MEDIUM if width ≥ 220, else SMALL.
  - `data class WidgetContent(val score: Int?, val band: Band?, val forecast: Int?, val level: Int?, val metrics: String?, val stats: String?, val next: String?, val checklist: List<ChecklistItem>, val asOf: String?, val signedOut: Boolean)`; `fun widgetContent(size: WidgetSize, s: Snapshot?, signedOut: Boolean, asOf: String?): WidgetContent`. SMALL: score, band, level. MEDIUM: plus forecast, metrics line from `today.metrics` (`"HRV 26 · Sleep 6h19 · BB 78"`, missing values left out), stats line (`"STR 18 END 12 REC 9 DIS 21 PHY 7 ORD 11"`), next unfinished training item. LARGE: plus up to 6 checklist items, unfinished first.
  - Widget declared with `SizeMode.Responsive` for 2×2, 4×2 and 4×4 cells, resizable both ways. Tapping a tappable item in LARGE runs `TickActionCallback` (calls `api.tick`, saves the snapshot, updates the widget); tapping elsewhere opens the app.

- [ ] **Step 1: Write the failing tests:**
  - `sizeFor(110, 110) == SMALL`, `sizeFor(250, 110) == MEDIUM`, `sizeFor(250, 250) == LARGE`.
  - LARGE content from the Task 2 fixture lists unfinished items before finished ones, max 6.
  - `widgetContent(any, null, signedOut = true, null).signedOut == true` and `score == null`.
  - SMALL content has `checklist` empty and `stats == null`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the widget files in the dark rugged style (Barlow Condensed numerals, band color on the score, "as of HH:MM" in small muted text).
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(app): resizable home-screen widget"`

### Task 6: Background refresh and notifications

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/work/{RefreshWorker.kt,EventNotifier.kt,Schedule.kt}`
- Modify: `MainActivity.kt` (enqueue on start; ask for `POST_NOTIFICATIONS` on Android 13+), `AndroidManifest.xml`
- Test: `app/src/test/java/com/wolfberserkr/huginn/work/{EventNotifierTest.kt,RefreshWorkerLogicTest.kt}`

**Interfaces:**
- Consumes: `Repository`, `HuginnApi.eventsSince`, `widgetContent`, `WeightSync` (Task 7, optional until then).
- Produces:
  - `fun newEvents(events: List<EventRow>, lastSeenCreatedAt: String?): List<EventRow>`: events created after the mark, oldest first.
  - `fun notificationText(e: EventRow): Pair<String, String>` (title, body): `level_up` → `"Strength reached level 12"`; `overall_level_up` → `"Level 15"`; `fading` → `"Endurance is fading"`; `low_forecast` → `"Tomorrow ≈ 48"` with the payload's `why`.
  - `suspend fun runRefresh(deps: RefreshDeps): RefreshOutcome` (pure orchestration, testable): sync weights → `repo.refresh()` → update widgets → notify `newEvents` → store the new mark. `enum class RefreshOutcome { OK, OFFLINE, SIGNED_OUT }`.
  - `RefreshWorker` = `CoroutineWorker` calling `runRefresh`, enqueued as unique periodic work `huginn-refresh`, every 60 min, network required.

- [ ] **Step 1: Write the failing tests:**
  - `newEvents` with mark `"2026-12-04T10:00:00Z"` returns only later events, oldest first; mark `null` returns none (first launch doesn't flood the phone).
  - `notificationText` for a `level_up` with stat `str` and payload `{level: 12}` → `("Strength reached level 12", …)`.
  - **Review focus 2:** `runRefresh` with an API that throws an auth error → `SIGNED_OUT`, the widget is updated with `signedOut = true`, no notifications, and it returns normally (no exception, so WorkManager doesn't retry in a loop).
  - `runRefresh` with a network error → `OFFLINE`, the cached snapshot is kept and the widget is still updated.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the worker, notifier (one channel "Huginn", events grouped) and scheduling.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(app): background refresh and notifications"`

### Task 7: Weigh-ins from Health Connect, with a typed fallback

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/health/{WeightSync.kt,WeighInMapping.kt,HealthPermission.kt}`, `app/src/main/java/com/wolfberserkr/huginn/ui/today/WeighInSheet.kt`
- Modify: `AndroidManifest.xml` (`android.permission.health.READ_WEIGHT`, Health Connect permission-rationale activity alias), `TodayScreen.kt` (`weigh:*` opens `WeighInSheet`), `RefreshWorker.kt` (call `WeightSync`)
- Test: `app/src/test/java/com/wolfberserkr/huginn/health/WeighInMappingTest.kt`

**Interfaces:**
- Consumes: `HuginnApi.uploadWeights`, `WeighIn` (Task 2).
- Produces:
  - `data class RawWeight(val time: Instant, val kg: Double)`; `fun weighInsToUpload(records: List<RawWeight>, lastSync: Instant?): List<WeighIn>`: records after `lastSync`, grouped by local date in `America/Aruba`, the latest record of each date, kg rounded to 0.1, sorted by date.
  - `class WeightSync(context, api, prefs)` with `suspend fun sync(): Int` (0 when Health Connect is unavailable or permission is missing; never throws for those) and `fun availability(): HcStatus` where `enum class HcStatus { READY, NO_PERMISSION, NOT_INSTALLED }`.
  - `WeighInSheet`: when `HcStatus.READY`, "Sync from Health Connect" plus a typed field; otherwise the typed field only (one number, kg, 40–250), which calls `uploadWeights(listOf(WeighIn(today, kg)))`.

- [ ] **Step 1: Write the failing tests:**
  - two records on the same Aruba date (07:00 and 07:05 local) → one `WeighIn` with the 07:05 value.
  - a record at `2026-12-05T02:30:00Z` → date `2026-12-04` (22:30 Aruba).
  - records before `lastSync` are skipped; `98.26` → `98.3`.
  - **Review focus 3:** with a fake that reports `NOT_INSTALLED`, `sync()` returns 0 without throwing, and the sheet's state shows only the typed field.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest`. Expected: FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "feat(app): weigh-ins from Health Connect with typed fallback"`

### Task 8: First install on the phone

No new code; checked by the owner on the phone with the backend live.

- [ ] **Step 1:** Push; confirm the CI run is green and the APK artifact exists. If the owner wants, merge to `main` so `android-latest` holds it.
- [ ] **Step 2:** The owner installs the APK, signs in, and sees today's readiness, forecast, stats at their replayed levels, and the checklist.
- [ ] **Step 3:** The owner adds the widget, resizes it through all three sizes, and ticks a fuel item from the large widget; the Viking app shows the same tick.
- [ ] **Step 4:** The owner grants Health Connect weight access and weighs in on the Arboleaf scale; within one refresh the weigh-in item ticks and THE SYSTEM's Body tab shows the weight. If Arboleaf doesn't appear in Health Connect, the typed fallback is used and noted.
