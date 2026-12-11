# Sleipnir Step 4: Workout Detail and Send to fenix Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Workout screen, pushed from Today and Plan, that shows the planned ride's zone chart and steps (or a gym
day's lifts), says whether it is on the fenix, and asks Jarvis for a sync or an adjustment.

**Architecture:**
- The screen text comes from a pure `workoutView()` in `:core`, built on step 2's `Workout.kt`.
- "Send to fenix" calls `api.pull()` (step 2). The Garmin mirror itself stays in Jarvis's routine step 9.

**Tech Stack:** Kotlin, Compose, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (the "Send to fenix" row of the
assumptions table, and Screens: Workout). Layout: handoff README §3.

## Global Constraints

- Zone colors are mapped onto Huginn's theme:
  - Z1 `Muted`
  - Z2 `Green`
  - Z3 `Amber` at 60 % alpha
  - Z4 `Amber`
  - Z5 `Red`

  The same mapping is used in steps 5, 6 and 9: put it in `app/.../ui/theme/Color.kt` as
  `fun zoneColor(z: Int): Color`.
- Zone bar heights: Z1 22 %, Z2 42 %, Z3 62 %, Z4 82 %, Z5 100 % of an 86 dp chart. Widths are proportional to
  minutes.
- The "Ask Jarvis" prefill is exactly `"Can you adjust <title>?"`. It is put in the composer, not sent.
- No emoji.

## Review Focus

1. **Pull without a trigger configured:** the button reads `"Queued for Jarvis's 13:09 run"` (from
   `PullResult.nextRunAt`), never "On your fenix". Test in Task 1.
2. **The workout changed after it was mirrored** (`onWatch` false because the hash differs): the screen shows "Send
   to fenix", not "On your fenix". Test in Task 1.
3. **Offline tap on Send to fenix:** a snackbar says "Offline. Try again when connected", and the button returns to
   its idle state. Test in Task 1 (state reducer).
4. **A gym day:** no chart, and each exercise row reads `"3 × 5 · 72.5 kg"`, or `"3 × 5 · Bodyweight"` when `kg`
   is null. Test in Task 1.
5. **Opening Workout for a date no longer in `week`** (the cache rolled over): the screen says "This session is no
   longer in the plan" with a back arrow. Test in Task 1.

---

### Task 1: Workout view model text

**Files:**
- Create: `core/.../sleipnir/WorkoutView.kt`
- Test: `test/.../sleipnir/WorkoutViewTest.kt`

**Interfaces:**
- Consumes: `PlanDayRow`, `stepRows`, `zoneBlocks`, `totalMinutes`, `minutesInZone`, `PullResult`.
- Produces:
```kotlin
data class WorkoutView(val whenLabel: String, val kicker: String, val title: String, val subtitle: String,
    val stats: List<Pair<String, String>>,      // ("Duration","51′"), ("Est. load","88"), ("Time in Z4","12′"); gym: ("Duration","55′"), ("Exercises","6"), ("Sets","17")
    val blocks: List<ZoneBlock>, val rows: List<StepRow>, val lifts: List<Pair<String, String>>, // gym: name to "3 × 5 · 72.5 kg"
    val onWatch: Boolean)
fun workoutView(date: String, s: Snapshot, now: Instant, zone: ZoneId): WorkoutView?   // null when the date isn't in week

sealed interface WatchButton { data object Idle : WatchButton; data object Sending : WatchButton
    data object OnWatch : WatchButton; data class Queued(val text: String) : WatchButton; data class Failed(val text: String) : WatchButton }
fun watchButton(onWatch: Boolean): WatchButton                                       // OnWatch when true, else Idle
fun afterPull(result: Result<PullResult>, zone: ZoneId): WatchButton
```
`afterPull` gives:
- success with `fired` → `Queued("Asked Jarvis to sync now")`;
- success without `fired` → `Queued("Queued for Jarvis's HH:MM run")`;
- an offline failure → `Failed("Offline. Try again when connected")`;
- any other failure → `Failed("Couldn't reach Jarvis")`.

- [ ] **Step 1: Write the failing tests:**
  - an H1 day gives the stats `("Duration","51′")`, `("Est. load", <estLoad>)`, `("Time in Z4","12′")`, 3 rows and
    10 blocks;
  - **Review focus 4:** a UA gym day gives no blocks, and a lift `"Barbell bench press"` to `"3 × 5 · 72.5 kg"`, with
    `"3 × 5 · Bodyweight"` when `kg` is null;
  - **Review focus 2:** `onWatch false` gives `watchButton == Idle`;
  - **Review focus 1:** `afterPull(success(PullResult(false, "<13:09 Aruba ISO>")))` gives
    `Queued("Queued for Jarvis's 13:09 run")`;
  - **Review focus 3:** `afterPull(failure(HuginnOfflineException("x")))` gives the offline `Failed`;
  - **Review focus 5:** an unknown date gives null;
  - `whenLabel` reads `"Today · 07:15"` when today's `RideRow` has a window, else `"Today"`, `"Tomorrow"` or
    `"Sat 12 Dec"`.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*WorkoutViewTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): workout view and watch button states`.

### Task 2: Workout screen

**Files:**
- Create: `app/.../ui/workout/WorkoutScreen.kt`, `app/.../ui/workout/ZoneChart.kt`
- Modify:
  - `app/.../ui/theme/Color.kt` (`zoneColor`);
  - `core/.../ui/Nav.kt`: `NavState` gains `prefill: String? = null`, plus `fun NavState.askJarvis(text: String):
    NavState` (tab 4, the stack cleared, `prefill` set) and `fun NavState.consumePrefill(): NavState`;
  - `app/.../ui/AppNav.kt`: render `Pushed.Workout` and pass `onAskJarvis = { nav = nav.askJarvis(it) }`.
- Test: `test/.../ui/NavTest.kt`

**Interfaces:** `WorkoutScreen(date: String, onBack: () -> Unit, onAskJarvis: (String) -> Unit)`.

- [ ] **Step 1: Build the screen:**
  - the back arrow, `whenLabel`, kicker, title (`headlineLarge`), subtitle, and the 3 stats;
  - a `ZoneChart` on a `Canvas`, with the step rows below it (a 6 dp zone-colored pill, name, duration and target);
  - or, for a gym day, the lift rows;
  - Send to fenix (outlined `Amber`), its states from Task 1, calling `AppGraph.api.pull()` in `AppGraph.appScope`.
    The `Sending` state shows a small progress indicator.
  - Ask Jarvis (text button).
- [ ] **Step 2: Add a `NavTest` case** to `test/.../ui/NavTest.kt`: `askJarvis("x")` selects tab 4 with
  `prefill "x"`, and `consumePrefill()` clears it. Run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 3: Push, check CI, and test on the phone from Plan and Today.**
- [ ] **Step 4: Commit** `feat(app): workout detail with send to fenix`.
