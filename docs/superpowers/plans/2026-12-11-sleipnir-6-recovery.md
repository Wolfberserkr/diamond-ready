# Sleipnir Step 6: Recovery (Stats and Trends Merged) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Recovery tab with, in this order:
- HRV, RHR and Body Battery tiles;
- 14-night HRV with the normal band;
- sleep stages;
- 42-day fitness, fatigue and form;
- the tomorrow card;
- then the existing Stats section and the existing Trends section.

The stats widget opens it scrolled to Stats.

**Architecture:**
- `:core` mappers build the new cards from `history`, `today.metrics`, `load` and `plans`.
- `StatsScreen` and `TrendsScreen` bodies become `LazyListScope` section functions that `RecoveryScreen` calls in one
  `LazyColumn`. Their composables, charts and the stat detail sheet are reused unchanged.

**Tech Stack:** Kotlin, Compose, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (Screens: Recovery; Navigation for the widget
deep link). Layout: handoff README §6.

## Global Constraints

- HRV normal band = mean ± 1 SD of `metrics.hrv` over the 30 days before today in `history`. With fewer than 14
  values there is no band, and the tile says "calibrating".
- Sleep stage colors: Deep `Amber`, REM `Green`, Light `OnDark` at 50 %, Awake `Red` at 70 %. Each has a text label,
  so color isn't the only cue.
- CTL is a solid `Amber` line; ATL a dashed `Amber` line at 60 %; form a `Muted` line, with a dashed zero line.
- The section keys `"stats"` and `"trends"` are stable, so `scrollTo` can find them.
- No emoji.

## Review Focus

1. **The stats widget tap** opens Recovery scrolled to the Stats header, both on a cold start and with the app
   already open. A relaunch from Recents doesn't scroll again. Test in Task 1 (`NavState`), then check by hand.
2. **No sleep stage minutes** (old `huginn_days` rows before step 1's metrics change): the sleep card shows hours
   only, with no stacked bar. Test in Task 1.
3. **Fewer than 42 days of load:** the chart draws what exists, left-aligned, without padding fake zeros. Test in
   Task 1.
4. **`load == null`** (backend not deployed): the fitness card is hidden, and Stats and Trends still render. Test in
   Task 1.
5. **Trends range switch inside the merged list** keeps its stored range and doesn't reset the scroll position. Check
   by hand.

---

### Task 1: Recovery mappers and the scroll request

**Files:**
- Create: `core/.../sleipnir/RecoveryMapping.kt`
- Modify: `core/.../ui/Nav.kt` (`scrollTo` is consumed once: `fun NavState.consumeScroll(): NavState`)
- Test: `test/.../sleipnir/RecoveryMappingTest.kt`, `test/.../ui/NavTest.kt`

**Interfaces (produces):**
```kotlin
data class Tile(val label: String, val value: String, val unit: String, val note: String)
fun recoveryTiles(s: Snapshot): List<Tile>       // HRV ("61","ms","Normal 48–60"), Resting HR ("52","bpm","Baseline 54"), Body Battery ("78","","Morning high")
data class NormalBand(val lo: Float, val hi: Float)   // not core.Band (the readiness bands)
data class HrvSeries(val values: List<Float?>, val band: NormalBand?)    // 14 nights, oldest first; null for a missing night
fun hrv14(s: Snapshot): HrvSeries
data class Stage(val name: String, val minutes: Int)
data class SleepCard(val total: String, val window: String?, val stages: List<Stage>) // "7h12", "23:05 → 06:17"
fun sleepCard(s: Snapshot, zone: ZoneId): SleepCard?
data class FitnessCard(val ctl: List<Float>, val atl: List<Float>, val form: List<Float>,
    val now: Triple<String, String, String>, val label: String)   // ("48","61","−13"), "Form · productive"
fun fitnessCard(s: Snapshot): FitnessCard?                         // last 42 rows of load
fun tomorrowCard(s: Snapshot, now: Instant, zone: ZoneId): List<String> // forecast line + the sleep/nap line from planCard
```

- [ ] **Step 1: Write the failing tests:**
  - tiles from a fixture with 30 days of HRV give the note `"Normal 48–60"`, and with 10 days `"Calibrating"`;
  - `hrv14` gives 14 values with null for a missing night;
  - **Review focus 2:** `sleepCard` with only `sleepH` gives `stages == emptyList()`, and with stage minutes gives 4
    stages in the order Deep, REM, Light, Awake;
  - **Review focus 3:** 20 load rows give series of 20 values;
  - **Review focus 4:** `load == null` gives `fitnessCard == null`;
  - `fitnessCard.label == "Form · productive"` for form −13;
  - **Review focus 1:** `NavTest`: `tabForExtra("stats")` gives `scrollTo "stats"`, and `consumeScroll()` clears it.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*RecoveryMappingTest' --tests '*NavTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): Recovery mappers`.

### Task 2: Stats and Trends as sections

**Files:**
- Modify: `app/.../ui/stats/StatsScreen.kt`, `app/.../ui/trends/TrendsScreen.kt`

**Interfaces (produces):**
- `fun LazyListScope.statsSection(snapshot: Snapshot?, onOpen: (String) -> Unit)`: the items `"stats"` (a section
  header), `"hex"`, `"overall"`, the stat rows and `"hint"`. The detail sheet stays owned by the caller.
- `fun LazyListScope.trendsSection(state: TrendsSectionState)`: the items `"trends"` (header), `"range"`,
  `"readout"`, the charts, `"patterns"` and `"habit"`.
- `@Composable fun rememberTrendsSectionState(snapshot: Snapshot?): TrendsSectionState` holds the range store, the
  scrub state and the derived points (what `TrendsScreen` held before).

- [ ] **Step 1: Move the bodies** into the section functions. Keep `StatsScreen()` and `TrendsScreen()` as thin
  wrappers for now, so nothing else changes in this task.
- [ ] **Step 2: Run** `./gradlew :core:test`, push, check CI, and check that Stats and Trends look unchanged on the
  phone.
- [ ] **Step 3: Commit** `refactor(app): Stats and Trends as list sections`.

### Task 3: Recovery screen and the widget deep link

**Files:**
- Create: `app/.../ui/recovery/RecoveryScreen.kt`, `app/.../ui/recovery/FitnessChart.kt`,
  `app/.../ui/recovery/SleepStages.kt`
- Modify:
  - `app/.../ui/AppNav.kt` (tab 3 → `RecoveryScreen(scrollTo, onScrolled)`);
  - `app/.../MainActivity.kt` (a tab request now carries `scrollTo`);
  - delete the `StatsScreen()` and `TrendsScreen()` wrappers once nothing calls them.

- [ ] **Step 1: Build `RecoveryScreen`:**
  - the eyebrow `"FROM GARMIN · 06:48"` (from `sync.garmin`) and the title "Recovery";
  - the tiles row, the HRV `Canvas` (line, translucent band, a dot on the latest value), the sleep card, the fitness
    chart with its three values and label, and the tomorrow card;
  - then `statsSection` and `trendsSection`, with `StatDetailSheet` owned here;
  - pull to refresh via `SnapshotViewModel`;
  - when `scrollTo == "stats"`, `LaunchedEffect` calls `listState.animateScrollToItem(index of key "stats")`, then
    `onScrolled()`.
- [ ] **Step 2: Check by hand** that the stats widget opens Recovery at Stats on a cold start and with the app open
  (Review focus 1), and that the range switch keeps the scroll position (Review focus 5).
- [ ] **Step 3: Run** `./gradlew :core:test`, push, and check that CI is green.
- [ ] **Step 4: Commit** `feat(app): Recovery tab with Stats and Trends merged`.
