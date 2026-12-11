# Sleipnir Step 5: Ride Analysis Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Analysis screen for one ride from `sleipnir_rides.detail`:
- the route drawn from the polyline with the best PR segment highlighted;
- six stats;
- HR-zone bars;
- the elevation area;
- Strava segments;
- Jarvis's takeaway.

**Architecture:**
- `:core` turns a `RideDetail` into display text and normalised geometry (points in a 0..1 box, keeping the aspect
  ratio).
- The app draws them on `Canvas`, with no map library.
- The best PR segment is marked in the segment list. Highlighting it on the route is deferred (see the end of Review
  Focus).

**Tech Stack:** Kotlin, Compose `Canvas`, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (Screens: Analysis). Layout: handoff README §5.

## Global Constraints

- Units come from `prefs.units` for distance and speed. Elevation is in metres. Times are in `America/Aruba`.
- The route uses `Amber` 3 dp on `Black`, with a start dot. No map tiles and no network for drawing.
- Zone colors come from `zoneColor` (step 4).
- No emoji.

## Review Focus

1. **A ride with no polyline or elevation** (Garmin-only, Strava not matched yet): the route and elevation cards are
   hidden, the stats and zones show, and segments read "Segments arrive when Strava syncs". Test in Task 1.
2. **An unsynced phone recording** (`Pushed.Analysis("local:<millis>")`): the screen shows the phone track's
   distance, time and climb, plus "Waiting for the fenix activity". It never shows Strava fields. The data comes from
   step 9. Until then, a `local:` id shows that line alone. Test in Task 1.
3. **A ride id no longer in `rides`:** "Ride not found" with back. Test in Task 1.
4. **Zone seconds that sum to 0 or are missing:** zone bars hidden, no divide by zero. Test in Task 1.
5. **A long ride** (a polyline of 5,000+ points): `routeShape` returns at most 1,000 points (even stride, keeping
   the first and last), so the Canvas stays smooth. Test in Task 1.

**Deferred:** the handoff highlights the best PR segment *on the route*. That needs each effort's start and end
index in the route stream (Strava `start_index`/`end_index`), which step 1 doesn't copy. In v1 the best segment is
marked in the segment list only. It is a follow-up for the backend and this screen.
---

### Task 1: Analysis view text and geometry

**Files:**
- Create: `core/.../sleipnir/AnalysisView.kt`
- Test: `test/.../sleipnir/AnalysisViewTest.kt`

**Interfaces:**
- Consumes: `RideDetailRow`, `decodePolyline`, `LatLng`, `Units`, `distanceText`, `unitLabel`.
- Produces:
```kotlin
data class Pt(val x: Float, val y: Float)                                // 0..1 box, y down
fun routeShape(points: List<LatLng>, aspect: Float = 2f): List<Pt>       // equirectangular with cos(lat) scaling, fitted and centred in an aspect:1 box
data class ZoneLine(val zone: Int, val minutes: Int, val pct: Int)
data class SegmentLine(val name: String, val meta: String, val time: String, val delta: String?, val pr: Boolean, val best: Boolean)
data class AnalysisView(val header: String, val synced: Boolean, val title: String, val route: List<Pt>,
    val stats: List<Pair<String, String>>, val zones: List<ZoneLine>, val elevation: List<Float>, // 0..1
    val segments: List<SegmentLine>, val segmentsNote: String?, val takeaway: String)
fun analysisView(rideId: String, s: Snapshot, zone: ZoneId): AnalysisView?
```
- `header`: `"Tue 8 Dec · 06:42"`.
- `stats`, in this order, with `"—"` for a missing value:
  - `("Distance · km", "34.2")`
  - `("Moving time", "1:32")`
  - `("Climbed · m", "486")`
  - `("Avg HR", "139")`
  - `("Load", "112")`
  - `("Aerobic TE", "3.4")`
- `SegmentLine`:
  - `meta` is `"1.2 km · PR"`, `"1.2 km · 2nd best"` or `"1.2 km"`;
  - `time` is `"4:12"`;
  - `delta` is `"−0:15"` or `"+0:08"`, null when `deltaS` is null.

- [ ] **Step 1: Write the failing tests:**
  - `routeShape` of a square of points gives x and y spans that respect the 2:1 box, with every point in [0,1];
  - the full fixture gives the 6 stats as listed (KM), and in MI `"Distance · mi"` is `"21.3"`;
  - zone lines from `zoneS [300, 3200, 1500, 500, 20]` give percentages that sum to 100 (± rounding 1);
  - **Review focus 1:** an empty polyline and elevation give an empty `route`, an empty `elevation`, and
    `segmentsNote == "Segments arrive when Strava syncs"`;
  - **Review focus 2:** `"local:123"` gives a view with the title `"Ride (phone)"` and the takeaway
    `"Waiting for the fenix activity"`;
  - **Review focus 3:** an unknown id gives null;
  - **Review focus 4:** `zoneS` empty or all 0 gives `zones` empty;
  - the segment at `bestSegmentIdx` has `best = true`;
  - **Review focus 5:** a 5,000-point route gives at most 1,000 shape points, and the first and last points are
    kept.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*AnalysisViewTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): ride analysis view and route geometry`.

### Task 2: Analysis screen

**Files:**
- Create: `app/.../ui/analysis/AnalysisScreen.kt`
- Modify:
  - `app/.../ui/AppNav.kt` (render `Pushed.Analysis`);
  - `app/.../ui/today/TodayScreen.kt` and `app/.../ui/plan/PlanScreen.kt` (these already push it; check the ids
    match `RideDetailRow.rideId`).

**Interfaces:** `AnalysisScreen(rideId: String, onBack: () -> Unit)`.

- [ ] **Step 1: Build the screen:**
  - the header row with a "Synced" tag;
  - the title;
  - the route `Canvas`, 2:1, filling the width (`Path` through the scaled points, with a start dot);
  - a 3 × 2 stats grid;
  - the zone bars (horizontal, `zoneColor`, minutes and %);
  - the elevation area `Canvas`;
  - the segment rows (a trophy icon for a PR, using Material `EmojiEvents` drawn as an outline in `Amber`, which is an
    icon, not an emoji character);
  - the takeaway text.
- [ ] **Step 2: Run** `./gradlew :core:test`, push, check CI, and open a synced ride on the phone.
- [ ] **Step 3: Commit** `feat(app): ride analysis screen`.
