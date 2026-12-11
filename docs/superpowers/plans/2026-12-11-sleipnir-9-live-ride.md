# Sleipnir Step 9: Live Ride Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In-ride guidance on the phone:
- elapsed time;
- the current workout step with a countdown and the next step;
- heart rate and zone from the fenix's HR broadcast;
- distance, speed and climb from GPS;
- Lap, Pause and Stop.

Stop saves the track locally and opens Analysis. The local recording is dropped once the fenix activity syncs.

**Architecture:**
- A pure `RideSession` in `:core` holds all ride state and arithmetic (elapsed with pauses, laps, distance, climb
  with hysteresis, zone, step cursor). Everything is unit-tested with injected timestamps.
- `RideRecorderService`, a foreground service in `:app`, feeds it GPS fixes (FusedLocation) and HR samples (BLE
  Heart Rate Service `0x180D`, characteristic `0x2A37`). It exposes the session as a `StateFlow` that `RideScreen`
  collects.

**Tech Stack:**
- Kotlin, coroutines;
- Android foreground service (types `location|connectedDevice`);
- `com.google.android.gms:play-services-location` (new dependency);
- Android BLE GATT;
- Compose;
- kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (Live ride; the non-goal "Replacing the fenix
recording"). Layout: handoff README §4.

## Global Constraints

- The phone recording is guidance only. It is never uploaded or written to Supabase.
- HR zones are Viking's: Z1 < 115, Z2 115–135, Z3 136–150, Z4 151–167, Z5 ≥ 168 bpm.
- Climb: add altitude gains only after a rise of at least 3 m from the last low (hysteresis), from fixes with
  vertical accuracy ≤ 10 m.
- Distance: the haversine sum of fixes with horizontal accuracy ≤ 20 m and an implied speed ≤ 90 km/h. Others are
  skipped.
- Vibrate 300 ms at each step change, and 3 × 150 ms when the workout ends.
- Matching a synced ride: a `rides` row whose `detail.startedAt` is within ±10 min of the local start. The local file
  is then deleted.
- Units from `prefs.units`. Elevation in metres.
- The status line reads exactly "GPS ready · HR connected", "GPS ready · no HR", "Waiting for GPS", "Recording" or
  "Paused". No emoji.

## Review Focus

1. **Pause time** isn't counted in elapsed time or in the step countdown, and resuming carries on in the same step.
   Test in Task 1.
2. **HR dropouts** (the watch stops broadcasting): HR shows "--" after 5 s without a sample, the status says "no HR",
   and it reconnects by itself without the owner doing anything. Test in Task 1 (the stale rule) and on the device.
3. **GPS jumps** (a 300 m teleport in 1 s at a tunnel exit) don't add distance. Test in Task 1.
4. **The process is killed mid-ride** (the system reclaims memory): the foreground service keeps running. If the
   service itself dies, the next app open offers "Resume ride" from the last saved checkpoint (written every 30 s).
   Test in Task 1 (serialisation), and on the device by hand.
5. **HR measurement format:** an 8-bit and a 16-bit value (flag bit 0) both parse, and RR intervals in the packet are
   ignored without breaking the parse. Test in Task 1.

---

### Task 1: Ride session logic

**Files:**
- Create: `core/.../ride/RideSession.kt`, `core/.../ride/HrMeasurement.kt`
- Test: `test/.../ride/RideSessionTest.kt`, `test/.../ride/HrMeasurementTest.kt`

**Interfaces:**
- Consumes: `PlanStep`, `stepCursor`, `StepCursor` (step 2).
- Produces:
```kotlin
enum class RideState { IDLE, RUNNING, PAUSED }
data class Fix(val atMs: Long, val lat: Double, val lng: Double, val altM: Double?, val hAccM: Float, val vAccM: Float?)
@Serializable data class TrackPoint(val atMs: Long, val lat: Double, val lng: Double, val altM: Double?)
@Serializable data class RideSnapshot(val startedAtMs: Long?, val state: String, val elapsedMs: Long, val pausedSinceMs: Long?,
    val distanceM: Double, val climbM: Double, val laps: List<Long>, val track: List<TrackPoint>, val lastLowAltM: Double?)
data class RideView(val state: RideState, val elapsedS: Int, val step: StepCursor?, val hr: Int?, val zone: Int?,
    val distanceM: Double, val avgKmh: Double, val climbM: Double, val status: String)

class RideSession(steps: List<PlanStep>, restore: RideSnapshot? = null) {
    fun start(nowMs: Long); fun pause(nowMs: Long); fun resume(nowMs: Long); fun lap(nowMs: Long); fun stop(nowMs: Long): RideSnapshot
    fun onFix(f: Fix); fun onHr(bpm: Int, nowMs: Long)
    fun view(nowMs: Long, gpsReady: Boolean, hrConnected: Boolean): RideView
    fun checkpoint(nowMs: Long): RideSnapshot
}
fun zoneOf(bpm: Int): Int
fun parseHrMeasurement(bytes: ByteArray): Int?          // null on an empty or short packet
fun matchesSynced(localStartMs: Long, startedAtIso: String): Boolean
```
`hr` is null when the last sample is older than 5 s (Review focus 2).

- [ ] **Step 1: Write the failing tests:**
  - **Review focus 1:** start at 0, pause at 60 s, resume at 120 s, view at 180 s gives `elapsedS == 120` and the
    step cursor at 120 s;
  - **Review focus 2:** HR at t=10 s, view at 16 s gives `hr == null`, and the status `"GPS ready · no HR"` when
    `hrConnected` is false;
  - **Review focus 3:** fixes 1 s apart 5 m apart add 5 m; a 300 m jump in 1 s adds 0; a fix with `hAccM 50` is
    skipped;
  - climb: altitudes 10, 11, 12, 11, 14, 15 give 5 m (the rise from the low of 10 to 15, counted once the 3 m
    threshold is passed);
  - `zoneOf(114) == 1`, `zoneOf(115) == 2`, `zoneOf(151) == 4`, `zoneOf(168) == 5`;
  - **Review focus 5:** `parseHrMeasurement(byteArrayOf(0x00, 0x8C.toByte()))` gives 140;
    `parseHrMeasurement(byteArrayOf(0x01, 0x8C.toByte(), 0x00))` gives 140; a packet with flag 0x10 and RR bytes
    after it gives the HR; an empty packet gives null;
  - **Review focus 4:** `checkpoint` → JSON → `RideSession(steps, restore)` gives the same `view` at the same time;
  - `matchesSynced(start, start+9min)` is true, and at +11 min false.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*RideSessionTest' --tests '*HrMeasurementTest'`. Expected:
  FAIL.
- [ ] **Step 3: Implement.** `kotlinx.serialization` is already a `:core` dependency.
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): live ride session, HR parsing and sync matching`.

### Task 2: Recorder service, BLE HR and GPS

**Files:**
- Create:
  - `app/.../ride/RideRecorderService.kt`;
  - `app/.../ride/HeartRateClient.kt`;
  - `app/.../ride/LocalRideStore.kt` (a JSON file in `filesDir/rides/`; checkpoint every 30 s; `list()`, `delete()`);
  - `app/.../ride/RidePermissionsActivity.kt` (a rationale screen like `PermissionsRationaleActivity`).
- Modify:
  - `gradle/libs.versions.toml` and `app/build.gradle.kts` (`play-services-location`);
  - `app/src/main/AndroidManifest.xml`:
    - `ACCESS_FINE_LOCATION`;
    - `BLUETOOTH_SCAN` (`neverForLocation`);
    - `BLUETOOTH_CONNECT`;
    - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`;
    - `VIBRATE`;
    - the `<service android:foregroundServiceType="location|connectedDevice">`.
  - `app/.../AppGraph.kt` (`ride: StateFlow<RideView?>`, bound to the service)

**Interfaces:**
- `HeartRateClient(context)`:
  - `fun samples(): Flow<Int>` scans for service `0x180D`, prefers the remembered address (DataStore), connects,
    enables notifications on `0x2A37`, and emits `parseHrMeasurement` values;
  - it reconnects with backoff 2, 4, 8 … 30 s;
  - `val connected: StateFlow<Boolean>`.
- `RideRecorderService` actions: `START(date)`, `PAUSE`, `RESUME`, `LAP`, `STOP`.
  - It runs `LocationRequest` at 1 s with high accuracy while RUNNING, and keeps the HR flow.
  - It updates an ongoing notification ("Climb 1 of 4 · 1:20 left") once per second.
  - On `STOP` it saves the snapshot, emits the local id `"local:<startedAtMs>"`, and stops itself.
- On app start, `LocalRideStore` files whose start matches a `rides` row (`matchesSynced`) are deleted.

- [ ] **Step 1: Implement.**
- [ ] **Step 2: Push and check that CI builds.**
- [ ] **Step 3: Commit** `feat(app): ride recorder service with BLE heart rate and GPS`.

### Task 3: Ride screen and Analysis hand-off

**Files:**
- Create: `app/.../ui/ride/RideScreen.kt`
- Modify:
  - `app/.../ui/AppNav.kt` (tab 2; on stop, push `Pushed.Analysis("local:<ms>")`);
  - `core/.../sleipnir/AnalysisView.kt` and its test: a `local:` id builds its stats from a `RideSnapshot` passed in
    (`fun analysisView(rideId: String, s: Snapshot, zone: ZoneId, local: RideSnapshot? = null)`);
  - `app/.../ui/analysis/AnalysisScreen.kt` (loads the local snapshot for `local:` ids).

- [ ] **Step 1: Add the failing test** to `AnalysisViewTest`: `"local:123"` with a `RideSnapshot` of 12,000 m and
  2,700 s gives `("Distance · km","12.0")` and `("Moving time","0:45")`, with the takeaway "Waiting for the fenix
  activity". Run it and watch it fail. Implement it, then run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 2: Build `RideScreen`:**
  - the status row (a dot that blinks while recording, static under "remove animations"), and the tag "fenix 6X
    Pro" when HR is connected;
  - the elapsed time in the display style;
  - the step card ("NOW · step 3/12", the countdown, the name, the target, the progress bar, "Next: …");
  - the 2 × 2 tiles (HR with the zone tag and a 5-segment bar; distance with the average speed; climbed; feels-like
    and wind from today's `RideRow`);
  - the elevation tile (the climb so far, as the spec says);
  - controls: idle shows one large "Start ride" pill (it checks permissions first, via `RidePermissionsActivity`);
    active shows Lap (52 dp), Pause/Resume (72 dp, primary) and Stop (52 dp; long-press to confirm, so a glove
    bump doesn't end the ride);
  - "Resume ride" when a checkpoint exists with no running service (Review focus 4).
- [ ] **Step 3: Test on the device** with the fenix set to Broadcast Heart Rate:
  - a 20-minute test ride with one pause;
  - turn the watch broadcast off and on mid-ride (Review focus 2);
  - force-stop the app process mid-ride (Review focus 4);
  - after the Garmin activity syncs, check that the local file is gone.
- [ ] **Step 4: Run** `./gradlew :core:test`, push, check that CI is green, and open the PR.
- [ ] **Step 5: Commit** `feat(app): live ride screen`.
