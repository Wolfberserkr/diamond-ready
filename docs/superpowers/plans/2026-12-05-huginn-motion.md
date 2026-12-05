# Huginn Motion (Update 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add subtle, watch-like motion to the Huginn app, plus a hexagon chart of the six stats
and an in-app level-up banner.

**Architecture:**
- Pure decision logic (which levels went up, hexagon axis values) goes in `:core`, with unit
  tests.
- Everything visual is Compose in `:app`, built from the platform animation APIs
  (`Animatable`, `animate*AsState`, `Crossfade`, `AnimatedVisibility`) through one small shared
  motion file.
- `:app` has no local Android SDK, so it is verified by CI (`.github/workflows/android.yml`)
  and by the owner on the phone through the `preview` release.

**Tech Stack:**
- Kotlin.
- Compose BOM 2025.09.00 (compose-ui 1.9, Material3).
- Glance (untouched).
- `./gradlew :core:test` for the core logic.

**Spec:** `docs/superpowers/specs/2026-12-05-huginn-motion-and-trends-design.md`, sections
"Motion (Update 1)", "Hexagon" and "Level-up banner".

## Global Constraints

- No new dependencies. No widget changes. No server changes.
- Feel:
  - Tab fade ~200 ms.
  - Dial / Trends lines / hexagon ~600 ms, ease-out.
  - XP bars ~500 ms, staggered.
  - Tick pop ~150 ms (scale ~1 → 1.15 → 1).
  - Nothing slower than ~0.6 s. No bounces, glows or particles.
- Opening animations replay every time a screen is shown. When new data arrives while a screen
  is shown, values animate from the old value to the new one, not from 0.
- Taps work mid-animation. Ticks are sent immediately.
- Honour the system "Remove animations" setting: final state, no motion. Compose scales
  durations by `ANIMATOR_DURATION_SCALE` through `MotionDurationScale`, so 0 snaps to the end.
  Don't hand-roll timing with `delay()` loops that would bypass this.
- Haptics come from `LocalHapticFeedback` (no VIBRATE permission):
  - `HapticFeedbackType.ToggleOn` on a checklist tick;
  - `HapticFeedbackType.LongPress` when a level-up banner appears.
- Palette from `ui/theme/Color.kt` only: `Amber`, `Muted`, `OnDark`, `Black`,
  `Band.color()`, and the track `Color(0xFF2A2A2A)`.
- Stat order and tags: Strength STR, Endurance END, Recovery REC, Discipline DIS, Physique PHY,
  Order ORD (`STAT_ORDER` in `StatsMapping.kt`).
- Banner copy: `"<STAT NAME IN CAPS> reached level <n>"`, e.g. `STRENGTH reached level 4`.
  Overall uses `OVERALL reached level <n>`.

## Review Focus

1. **Refresh while a screen is open.** The dial, bars and hexagon must glide from the old value
   to the new one, not jump to 0 and replay. Owned by Task 2 (`rememberEntrance` +
   `animateFloatAsState` split).
2. **Tab switched mid-animation.** Coming back to a tab replays its entrance cleanly. No stuck,
   half-drawn state. Owned by Task 2; the `Crossfade` remounts screens.
3. **Several stats level up in one refresh.** Banners show one after another, never on top of
   each other, and none is lost. Owned by Task 1 (`levelUps` returns all of them, in order)
   and Task 5 (queue).
4. **First install, or signed out then back in.** A null previous snapshot gives no banner.
   Owned by Task 1 (test `nullPreviousGivesNone`).
5. **Readiness null in the morning, or an empty Stats screen.** Animations must not crash or
   draw on empty data. Owned by Tasks 3 and 4, which keep the existing null branches.

---

### Task 1: Core: level-up diff and hexagon values

**Files:**
- Create: `core/src/main/kotlin/com/wolfberserkr/huginn/core/ui/LevelUps.kt`
- Create: `core/src/main/kotlin/com/wolfberserkr/huginn/core/ui/Hexagon.kt`
- Test: `core/src/test/kotlin/com/wolfberserkr/huginn/core/ui/LevelUpsTest.kt`
- Test: `core/src/test/kotlin/com/wolfberserkr/huginn/core/ui/HexagonTest.kt`

**Interfaces:**
- Consumes: `StatRow(stat, xp, level, ...)`, `StatCard`, `statName(key)` and `statCards(...)`
  from `StatsMapping.kt`.
- Produces:
  - `data class LevelUp(val key: String, val label: String, val level: Int)`, where `label` is
    already caps, e.g. "STRENGTH" or "OVERALL".
  - `fun levelUps(previous: List<StatRow>?, current: List<StatRow>): List<LevelUp>`. The order
    is the six stats in STAT_ORDER, then overall (`"all"`) last.
  - `fun LevelUp.message(): String` returns `"$label reached level $level"`.
  - `data class HexAxis(val tag: String, val value: Float, val fading: Boolean)`
  - `data class Hexagon(val axes: List<HexAxis>, val scaleMax: Int)`
  - `fun hexagon(cards: List<StatCard>): Hexagon?`. It returns null when `cards` is empty.
    Axis value = `level + progress`. `scaleMax = max(5, ceil(max value))`. Tag = the first
    three letters of `key` in caps.

- [ ] **Step 1: Write the failing tests.**
  - `LevelUpsTest`:
    - `nullPreviousGivesNone`: `levelUps(null, rows)` is empty.
    - `sameLevelsGiveNone`
    - `oneStatUp`: str 3→4 gives `[LevelUp("str","STRENGTH",4)]`.
    - `multipleInStatOrderOverallLast`: ord 3→4, str 3→4 and all 3→4 give keys
      `["str","ord","all"]`.
    - `levelDownIgnored`: 4→3 is empty.
    - `statMissingFromPreviousIgnored`
    - `jumpTwoLevelsReportsNewLevel`: 3→5 gives level 5.
    - `messageText`: `"STRENGTH reached level 4"` and `"OVERALL reached level 7"`.
  - `HexagonTest`:
    - `emptyIsNull`
    - `sixAxesInStatOrderWithTags`: tags `["STR","END","REC","DIS","PHY","ORD"]`.
    - `valueIsLevelPlusProgress`: a level 3 card with progress 0.5f gives 3.5f.
    - `scaleMaxAtLeastFive`: all level 3 gives 5.
    - `scaleMaxRoundsUp`: a max value of 6.2 gives 7.
    - `fadingCarried`

- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew :core:test --tests '*LevelUpsTest' --tests '*HexagonTest'`
  - Expected: compile failure (unresolved `levelUps`, `hexagon`).

- [ ] **Step 3: Implement.** Labels come from `statName(key)?.uppercase()`, and `"all"` maps to
  `"OVERALL"`. Iterate `STAT_ORDER` order via `statCards`/`statName` rather than duplicating the
  list.

- [ ] **Step 4: Run and see them pass.**
  - Run: `./gradlew :core:test`
  - Expected: BUILD SUCCESSFUL, all tests pass.

- [ ] **Step 5: Commit.** Message: `feat(core): level-up diff and hexagon axis values`.

### Task 2: App: shared motion helpers and the tab fade

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/motion/Motion.kt`
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/AppNav.kt`. Wrap the `when (selected)`
  in `Crossfade(targetState = selected, animationSpec = tween(Motion.TAB_MS))`.

**Interfaces:**
- Produces, in `Motion.kt`:
  - `object Motion { const val TAB_MS = 200; const val SWEEP_MS = 600; const val BAR_MS = 500; const val BAR_STAGGER_MS = 60; const val POP_MS = 150 }`
  - `@Composable fun rememberEntrance(durationMs: Int = Motion.SWEEP_MS, delayMs: Int = 0): State<Float>`.
    It goes 0 → 1 once per composition entry, with `FastOutSlowInEasing`. It uses an
    `Animatable` started in `LaunchedEffect(Unit)`. Because `Crossfade` remounts screens on tab
    change, this replays each time a screen opens.
  - `@Composable fun animatedValue(target: Float, durationMs: Int = Motion.SWEEP_MS): Float`.
    This is `animateFloatAsState`: it glides old → new when data changes.
  - The pattern every screen uses: `shown = animatedValue(target) * entrance`. The entrance
    supplies the replay from 0; `animatedValue` supplies the old → new glide.
  - `fun countText(value: Float): String`, which is `value.roundToInt().toString()`, for
    count-up numerals.

- [ ] **Step 1: Add `Motion.kt` and the `Crossfade` in `AppNav`.**
- [ ] **Step 2: Check it compiles in CI.** Push and wait for the `android` workflow to go
  green. CI is the only Android compile; batch the push with Task 3 if convenient.
- [ ] **Step 3: Commit.** Message: `feat(app): shared motion helpers and tab fade`.

### Task 3: Today: dial sweep, count-ups and checklist pop

**Files:**
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/today/ReadinessDial.kt`
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/today/TodayScreen.kt` (`ForecastCard`,
  `ZoneBar`, `ChecklistRow`)

**Interfaces:**
- Consumes: `rememberEntrance`, `animatedValue`, `countText` and `Motion.*` from Task 2.

Steps:
- [ ] **Step 1: Readiness dial.**
  - The arc sweep uses `shown`, where `shown = animatedValue(score) * entrance`.
  - The numeral shows `countText(shown)`.
  - The band label and "calibrating" appear unanimated.
- [ ] **Step 2: Forecast and zone bar.**
  - The forecast numeral counts up the same way.
  - `ZoneBar` draws its marker at the animated fraction. Keep the `frac > 0` / `frac < 1`
    weight guards, because a weight of 0 throws.
- [ ] **Step 3: Checklist pop.**
  - When `item.done` flips to true, run the box scale 1 → 1.15 → 1 over `Motion.POP_MS` (an
    `Animatable` keyed on `item.done`).
  - Fade in the ✓.
  - Animate the label colour to `Muted` with `animateColorAsState`.
  - Call `haptic.performHapticFeedback(HapticFeedbackType.ToggleOn)` inside the click handler,
    before `onTick`. The tick request must not wait on any animation.
  - No pop on first composition of an already-done item: key the pop on a change, not on the
    initial value.
- [ ] **Step 4: CI green.** Commit message: `feat(app): animate readiness dial, forecast and checklist ticks`.

### Task 4: Stats: XP bar fill, level count-up and hexagon

**Files:**
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/stats/StatHexagon.kt`
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/stats/StatsScreen.kt`

**Interfaces:**
- Consumes: `hexagon(cards)`, `Hexagon` and `HexAxis` from Task 1. Motion helpers from Task 2.

Steps:
- [ ] **Step 1: `@Composable fun StatHexagon(hex: Hexagon, modifier: Modifier = Modifier)`.**
  - A Canvas, about 220 dp square.
  - Axis 0 points straight up, then clockwise every 60°.
  - Faint rings (`Muted` at alpha ~0.25) at each whole level from 1 to `scaleMax`.
  - Faint spokes.
  - Value polygon: `Amber` at alpha ~0.25 for the fill, plus a 2 dp `Amber` outline. Each
    vertex radius is `value / scaleMax × outer`.
  - Fading axes get a small `Muted` dot at their vertex.
  - Tags (`labelMedium`, `Muted`) sit just outside each spoke tip, drawn with Text overlays or
    `drawText`.
  - It grows from the centre: radius × `entrance`, glide via `animatedValue` per axis.
- [ ] **Step 2: Place it.** It goes in `StatsScreen` as the first LazyColumn item, above
  `OverallCard`, and only when `hexagon(cards) != null`.
- [ ] **Step 3: XP bars fill.**
  - `XpBar` takes an extra `delayMs` and fills via `animatedValue(progress) × rememberEntrance(Motion.BAR_MS, delayMs)`.
  - The stagger is `index × Motion.BAR_STAGGER_MS` down the list, with overall first at 0.
  - Keep the weight-0 guards.
- [ ] **Step 4: Level numerals.** `OverallCard` and `StatCardView` level numerals count up via
  `countText`, in step with their bar.
- [ ] **Step 5: CI green.** Commit message: `feat(app): stats hexagon and animated XP bars`.

### Task 5: Trends line draw-in and the level-up banner

**Files:**
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/trends/TrendsScreen.kt` (`ReadinessChart`,
  `Sparkline`, `drawSeries`)
- Create: `app/src/main/java/com/wolfberserkr/huginn/ui/LevelUpBanner.kt`
- Modify: `app/src/main/java/com/wolfberserkr/huginn/ui/AppNav.kt` (overlay the banner)

**Interfaces:**
- Consumes: `levelUps`, `LevelUp` and `message()` from Task 1. Motion helpers from Task 2.
  `AppGraph.repository.snapshot: StateFlow<Snapshot?>`.
- Produces: `class LevelUpViewModel : ViewModel()` with `val current: StateFlow<LevelUp?>` and
  `fun dismiss()`.

Steps:
- [ ] **Step 1: Line draw-in.**
  - `drawSeries` takes a `reveal: Float` (0..1). It draws only points with
    `x <= left + reveal × width`. The last segment is cut at that x, which is simple
    interpolation.
  - Gaps still break the line.
  - Readiness and every sparkline use `rememberEntrance(Motion.SWEEP_MS)`.
  - Forecast rings fade in after the line: alpha = `((entrance - 0.7f) / 0.3f).coerceIn(0f, 1f)`.
- [ ] **Step 2: `LevelUpViewModel`.**
  - Collect `AppGraph.repository.snapshot`, and keep the previous non-null snapshot's `stats`.
  - On each new non-null snapshot, append `levelUps(prev?.stats, new.stats)` to a queue. Then
    set `prev = new`.
  - The first non-null snapshot has `prev = null`, which gives no banner. This covers first
    install and the cached load.
  - `current` is the head of the queue. `dismiss()` pops it.
  - Auto-dismiss after 3000 ms, via a `LaunchedEffect(current)` in the UI or a coroutine in
    the view model.
- [ ] **Step 3: `@Composable fun LevelUpBanner(up: LevelUp?, onDismiss: () -> Unit)`.**
  - It is overlaid at the top of the `AppNav` content `Box` (`Alignment.TopCenter`).
  - `AnimatedVisibility` with `slideInVertically { -it } + fadeIn()`, and the reverse to leave.
    The duration is `Motion.SWEEP_MS` or less.
  - A dark strip (`Color(0xFF1A1A1A)`) with an `Amber` 2 dp left accent. The text is
    `up.message()` in `titleMedium`, `OnDark`.
  - Tap dismisses.
  - Call `performHapticFeedback(HapticFeedbackType.LongPress)` once when a new `up` appears.
- [ ] **Step 4: Ship it.**
  - CI green. Commit message: `feat(app): trends line draw-in and level-up banner`.
  - Then send the owner the preview link once the `preview` release asset updates.

## Known limit (accepted)

`RefreshWorker` refreshes the cached snapshot in the background. If a level-up happens while
the app is closed and the worker has already cached it, the cached → fresh comparison at the
next launch sees no change, so no banner appears. The notification still covers that case. A
banner for every missed level-up would need a persisted "last levels seen in-app" mark. That
is out of scope for Update 1.
