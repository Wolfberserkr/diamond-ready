# Sleipnir Step 3: Tabs, Today and Plan Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the three tabs with Today, Plan, Ride, Recovery and Jarvis, add a push stack for Workout, Analysis
and Connections, rework Today to the prototype's layout, and build the Plan screen.

**Architecture:**
- The text and shapes each screen shows come from pure `:core` mappers, unit-tested.
- Composables only lay them out.
- Navigation state (tab plus push stack) is a small pure class in `:core`, held by `AppNav`.
- Screens not built yet (Ride, Jarvis, the pushed screens) get a placeholder composable that later steps replace.

**Tech Stack:** Kotlin, Jetpack Compose Material3, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (Navigation, Screens: Today and Plan). Layout
reference: `docs/design_handoff_sleipnir_mtb/README.md` §1–2 and the prototype.

Paths shorten as in step 2: `core/...`, `test/...`, `app/...`.

## Global Constraints

- Huginn's theme only: `Black`, `Amber`, `Red`, `Green`, `OnDark`, `Muted` and the Barlow Condensed type styles. No
  Nocturne colors.
- Tab indices: Today 0, Plan 1, Ride 2, Recovery 3, Jarvis 4. `Crossfade(tween(Motion.TAB_MS))` between tabs.
- Pushed screens slide in from the right over `Motion.TAB_MS`. The owning tab stays highlighted: Workout → Plan,
  Analysis → Today, Connections → Today.
- Stale: a source last synced more than 6 h ago reads `"<Source> <n>h ago"` in `Muted`. Otherwise it reads
  `"<Source> HH:MM"`.
- No emoji. 16 dp screen padding, 12 dp gaps, 44 dp minimum touch targets.
- All times are in `America/Aruba`.

## Review Focus

1. **Snapshot without Sleipnir data** (the backend isn't deployed, or the reads failed): Today shows exactly what it
   shows now, plus nothing broken. The session card, week bars, last ride and sync tags are hidden, and Plan shows
   "Plan not synced yet". Tests in Tasks 2 and 3.
2. **The stats widget tap** still opens the Stats content (now inside Recovery, scrolled to it). Covered by `TabsTest`
   in Task 1, then a manual check in step 6.
3. **Back from a pushed screen** returns to the screen it came from, and system back on a tab other than Today goes
   to Today before exiting. Test in Task 1.
4. **Week crossing a month** (Mon 28 Dec .. Sun 3 Jan): the grid's dates and the "Today, Thursday 31" heading are
   right. Test in Task 3.
5. **No session today** (a rest day) or no ride window: the session card shows the rest line and hides the window
   box. Test in Task 2.

---

### Task 1: Tabs and the push stack

**Files:**
- Modify: `core/.../ui/Tabs.kt`; `test/.../ui/TabsTest.kt`; `app/.../ui/AppNav.kt`
- Create: `core/.../ui/Nav.kt`; `test/.../ui/NavTest.kt`; `app/.../ui/Placeholder.kt`

**Interfaces (produces):**
```kotlin
// Tabs.kt
const val TAB_STATS = "stats"            // kept: the stats widget sends it
const val TAB_RECOVERY = "recovery"
object TabIndex { const val TODAY = 0; const val PLAN = 1; const val RIDE = 2; const val RECOVERY = 3; const val JARVIS = 4 }
fun tabForExtra(value: String?): Int?    // "stats" and "recovery" -> RECOVERY; else null

// Nav.kt
sealed interface Pushed {
    data class Workout(val date: String) : Pushed
    data class Analysis(val rideId: String) : Pushed     // "local:<startMillis>" for an unsynced phone recording
    data object Connections : Pushed
}
data class NavState(val tab: Int = TabIndex.TODAY, val stack: List<Pushed> = emptyList(), val scrollTo: String? = null)
fun NavState.selectTab(i: Int): NavState            // clears the stack
fun NavState.push(p: Pushed): NavState
fun NavState.back(): NavState?                      // pops; on a non-Today tab with an empty stack, goes to Today; null = exit
fun NavState.highlightedTab(): Int                  // the owning tab of the top pushed screen, else tab
```
`tabForExtra("stats")` also sets `scrollTo = "stats"`. `AppNav` reads `NavState.scrollTo` and passes it to Recovery.

- [ ] **Step 1: Write the failing tests:**
  - `TabsTest`: `tabForExtra(TAB_STATS) == 3`; `tabForLaunch` keeps its Recents rule.
  - `NavTest`:
    - push Workout from Plan, then `back()` gives Plan with an empty stack;
    - **Review focus 3:** `back()` on Jarvis with an empty stack gives Today, and on Today it gives null;
    - `highlightedTab()` with Analysis on top gives 0, and with Workout on top gives 1;
    - `selectTab` clears the stack.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*TabsTest' --tests '*NavTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - `AppNav` keeps `NavState` in `rememberSaveable` (with a Saver of the tab and the stack).
  - It draws 5 `NavigationBarItem`s. The Ride item's icon is a 40 dp circle outlined in `Amber`.
  - A `BackHandler` calls `back()`.
  - It shows the top pushed screen with `AnimatedContent` sliding in from the right, over the crossfaded tab.
  - Ride, Jarvis and the three pushed screens render `Placeholder(title)` for now. Recovery renders the current
    `StatsScreen()` (step 6 replaces it).
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS. Push and check that CI builds the APK.
- [ ] **Step 5: Commit** `feat(app): five tabs and a push stack`.

### Task 2: Today mappers

**Files:**
- Create: `core/.../sleipnir/TodayMapping.kt`
- Test: `test/.../sleipnir/TodayMappingTest.kt`

**Interfaces:**
- Consumes: step 2's models, `Units`, `distanceText`; `rideCard` (`core/ride`); `nextShift`.
- Produces:
```kotlin
fun eyebrow(s: Snapshot, now: Instant, zone: ZoneId): String         // "THU 10 DEC · MAIN CUT · WEEK 14"; without phase: "THU 10 DEC"
data class SyncTag(val label: String, val stale: Boolean, val accent: Boolean)
fun syncTags(sync: SyncTimes?, now: Instant, zone: ZoneId): List<SyncTag> // Garmin, Strava, Jarvis; a null time is left out
data class SessionCard(val kicker: String, val duration: String?, val title: String, val subtitle: String, val date: String, val canStart: Boolean)
fun sessionCard(s: Snapshot, now: Instant, zone: ZoneId): SessionCard? // today's sleipnir_plan row; null when week is null
data class WeekBar(val day: String, val fraction: Float, val state: String) // state: done | today | planned
data class WeekLoad(val bars: List<WeekBar>, val header: String)       // header "Load 412 / 640"
fun weekLoad(s: Snapshot, now: Instant, zone: ZoneId): WeekLoad?
data class LastRide(val rideId: String, val title: String, val meta: String)
fun lastRide(s: Snapshot, units: Units, zone: ZoneId): LastRide?      // "Arikok loop · Tue", "34.2 km · 486 m · 2 Strava PRs"
fun jarvisLine(s: Snapshot, now: Instant, zone: ZoneId): String?      // today's moved.reason, else the forecast's why
```
- Kicker examples:
  - `"Today · Trail"` for a ride, using the ride title's first word for H2 and the code's name otherwise;
  - `"Today · Gym"`;
  - `"Today · Rest"` (no duration, `canStart false`).
- `WeekBar.fraction` = the day's load ÷ the week's max of (actual or planned).
- `header` = Σ actual load for the past days and today ÷ Σ `estLoad` for the week, both rounded.

- [ ] **Step 1: Write the failing tests:**
  - `eyebrow` with phase `2`, week 14 on Thu 10 Dec 2026 gives `"THU 10 DEC · MAIN CUT · WEEK 14"`;
  - `syncTags`: Garmin at 06:48 with now 08:00 gives `SyncTag("Garmin 06:48", false, false)`; at 01:30 with now
    08:00 gives `"Garmin 6h ago"` (stale); Jarvis has `accent = true`;
  - **Review focus 1:** a snapshot with `week = null`, `rides = null`, `load = null`, `sync = null` gives null or
    empty from every mapper;
  - **Review focus 5:** a rest day gives a `SessionCard` with `canStart false` and `duration null`;
  - `weekLoad` gives 7 bars Mon–Sun with the right states and the header `"Load 412 / 640"` for the fixture;
  - `lastRide` in MI gives `"21.3 mi · 486 m · 2 Strava PRs"`, and with 0 PRs omits the PR part;
  - no output contains an emoji.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*TodayMappingTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): Today mappers for Sleipnir`.

### Task 3: Plan mappers

**Files:**
- Create: `core/.../sleipnir/PlanMapping.kt`
- Test: `test/.../sleipnir/PlanMappingTest.kt`

**Interfaces (produces):**
```kotlin
data class PhaseSeg(val name: String, val weeks: Int, val fill: Float)   // fill: 1 past, 0 future, week/weeks for the current one
fun phaseStrip(p: PlanPhase?): List<PhaseSeg>
data class GridDay(val date: String, val abbr: String, val day: Int, val icon: String, val isToday: Boolean) // icon: done|rest|gym|ride
fun planGrid(week: List<PlanDayRow>, now: Instant, zone: ZoneId): List<GridDay> // Mon..Sun of the current week
data class SessionRow(val icon: String, val eyebrow: String, val title: String, val meta: String, val status: String, val opens: Pushed?)
// status: done | open | moved | none.  opens: Analysis(rideId) for a done ride, Workout(date) for a planned ride or gym day.
data class DayDetail(val heading: String, val shifts: List<String>, val rows: List<SessionRow>, val footnote: String?)
fun dayDetail(date: String, s: Snapshot, now: Instant, zone: ZoneId): DayDetail
```
- `heading`: `"Today, Thursday 10"`, `"Tomorrow, Friday 11"`, else `"Saturday 12"`.
- `shifts`: `"Night 23:00–07:00"` for each `life_shifts` row starting that local date.
- `eyebrow`: `"RIDE · 1H32"` or `"GYM · 55′"`.
- `footnote`: `moved.reason` (`"Moved by Jarvis: after a night shift"`), else null.
- A rest day whose previous night had a shift adds one row from `planCard`'s sleep line.

- [ ] **Step 1: Write the failing tests:**
  - `phaseStrip` with phase 2, week 3 of 8 gives the first segment `fill 1`, the second `0.375` and the rest `0`;
  - **Review focus 4:** `planGrid` for now = Thu 31 Dec 2026 gives Mon 28 .. Sun 3 with the right `day` numbers, and
    `dayDetail` gives the heading `"Today, Thursday 31"`;
  - a done ride row has `status done` and opens `Analysis(rideId)`;
  - a moved ride has `status moved` and the footnote `"Moved by Jarvis: deload week"`;
  - **Review focus 1:** `week = null` gives an empty grid;
  - a night shift on that date lists `"Night 23:00–07:00"`.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): Plan mappers`.

### Task 4: Today screen

**Files:**
- Modify: `app/.../ui/today/TodayScreen.kt`
- Create: `app/.../ui/today/SessionCard.kt`, `app/.../ui/today/WeekBars.kt`, `app/.../ui/today/SyncTags.kt`

**Interfaces:**
- Consumes: Task 2 mappers; `ReadinessDial`; `RideCard`.
- `TodayScreen(onOpen: (Pushed) -> Unit, onTab: (Int) -> Unit)`.

- [ ] **Step 1: Lay out the items in this order** (`LazyColumn` with stable keys):
  1. `header`: the eyebrow, "Morning, Wolf" (or "Afternoon", "Evening" by the local hour), and an icon button
     that opens `Pushed.Connections`.
  2. `sync`: the sync tags.
  3. `dial`: the existing dial, the contributors (`readiness.why`), and a "Tomorrow <score> · <why>" row that
     opens Recovery.
  4. `jarvis`: a 28 dp circle with "J" and `jarvisLine`, opening the Jarvis tab.
  5. `session`: `SessionCard`, with the existing `RideCard` inside it as the window box. Start ride → the Ride tab;
     Workout → `Pushed.Workout(date)`.
  6. `week`: the 7 bars (done filled `Amber`, today outlined `Amber`, planned `Muted`) and the header.
  7. `lastride`: the row, opening `Pushed.Analysis`.
  8. Then the existing illness, metrics, sleep, forecast and checklist items, unchanged.

  Remove the standalone `item("ride")`, which now sits inside the session card.
- [ ] **Step 2: Run** `./gradlew :core:test`, push, and check that CI is green.
- [ ] **Step 3: Install the preview APK.** Check that Today renders with the backend data, and with the backend
  missing (Review focus 1).
- [ ] **Step 4: Commit** `feat(app): Today with session, week load and last ride`.

### Task 5: Plan screen

**Files:**
- Create: `app/.../ui/plan/PlanScreen.kt`
- Modify: `app/.../ui/AppNav.kt` (tab 1)

- [ ] **Step 1: Build `PlanScreen(onOpen: (Pushed) -> Unit)`:**
  - the phase strip (weights from `weeks`, `Amber` fill);
  - the 7-day grid (selected day ringed `Amber` with a tint; today ringed `OnDark`; icons drawn as simple vector
    shapes or Material icons, no emoji);
  - then `dayDetail` for the selected day (default today, kept in `rememberSaveable`): the heading, shift tags,
    session rows (a trailing check, chevron or bent arrow by status) and the footnote;
  - pull to refresh as on Stats (`SnapshotViewModel.refresh`).
- [ ] **Step 2: Run** `./gradlew :core:test`, push, check CI, and check the APK on the phone.
- [ ] **Step 3: Commit** `feat(app): Plan screen`. Post the APK link from the run in the PR.
