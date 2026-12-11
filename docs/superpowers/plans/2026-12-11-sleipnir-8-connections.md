# Sleipnir Step 8: Connections Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Connections screen, pushed from Today's header, with:
- four source cards with their last sync;
- the Sleipnir settings (Jarvis may change the plan, Mirror chat to Telegram, km/mi);
- whether workouts go to the fenix;
- Sync now.

**Architecture:**
- Pure `:core` mappers give the card text and the Sync now label states.
- Settings save through `api.savePrefs()` with an optimistic update. The previous value comes back on failure.
- Sync now runs `compute()`, `pull()` and `repository.refresh()` in `AppGraph.appScope`, so leaving the screen
  doesn't cancel it.

**Tech Stack:** Kotlin, Compose, kotlin.test.

**Spec:** `docs/superpowers/specs/2026-12-11-sleipnir-design.md` (Screens: Connections; the `prefs` and `pull`
actions; Questions 1–3). Layout: handoff README §8.

## Global Constraints

- Card order and names:
  - Garmin Connect, "fenix 6X Pro";
  - Strava, "Wolfberserkr";
  - Jarvis, "Telegram · life-bot";
  - Health Connect, "Arboleaf scale".
- Tags read "HH:mm" (Aruba), "Yesterday HH:mm", or "<n>h ago" in `Muted` when older than 6 h. Without data they read
  "Never".
- "Jarvis may change the plan" is stored only. Until the planner reads it (spec Question 2), its subtitle reads
  "Saved. The plan follows it once THE SYSTEM supports it." Never imply it already works.
- "Workouts on the fenix" shows `On`/`Off` text from `life_profile.prefs.vikingGarmin`, with the subtitle "Set in THE
  SYSTEM". It is not a switch (spec Question 3, recommended option).
- Sync now labels: "Sync now" → "Syncing…" → "Synced just now", "Asked Jarvis to sync now", "Queued for Jarvis's
  HH:mm run", or "Offline. Try again when connected".
- No emoji.

## Review Focus

1. **A prefs save fails:** the toggle flips back and a snackbar says "Couldn't save. Try again". The repository's
   cached prefs are unchanged. Test in Task 1.
2. **Two quick taps on the same toggle:** the final state matches the last tap, and no save sends a stale value.
   Saves are serialised and the newest wins. Test in Task 1.
3. **Sync now tapped twice:** the second tap is ignored while one is running. Test in Task 1.
4. **Units switch:** Today, Plan, Analysis and Ride all re-render in the new unit without a restart (they read
   `snapshot.prefs`). Check by hand.
5. **The `life_profile` read fails:** the fenix row reads "Unknown", not "Off". Test in Task 1.

---

### Task 1: Connections mappers and settings logic

**Files:**
- Create: `core/.../sleipnir/Connections.kt`
- Modify:
  - `core/.../data/SleipnirModels.kt` (`SyncTimes` gains `weighIn: String? = null` and
    `watchMirror: Boolean? = null`);
  - `core/.../data/Repository.kt` (`suspend fun replacePrefs(p: SleipnirPrefs)`, persisted like `replaceToday`);
  - `app/.../data/SupabaseHuginnApi.kt`:
    - `watchMirror` from `life_profile.prefs->vikingGarmin` (null on a failed read);
    - `weighIn` = the newest `viking_docs` `weights` `updated_at`.
- Test: `test/.../sleipnir/ConnectionsTest.kt`

**Interfaces (produces):**
```kotlin
data class SourceCard(val name: String, val account: String, val tag: String, val stale: Boolean, val data: String)
fun sourceCards(s: Snapshot?, now: Instant, zone: ZoneId): List<SourceCard>
fun watchMirrorText(s: Snapshot?): String                // "On" | "Off" | "Unknown"
class PrefsSaver(api: HuginnApi, repo: Repository, scope: CoroutineScope) {
    val saving: StateFlow<Boolean>
    fun set(update: (SleipnirPrefs) -> SleipnirPrefs, onError: (String) -> Unit)  // optimistic; serialised; newest wins
}
class SyncNow(api: HuginnApi, repo: Repository, scope: CoroutineScope, zone: ZoneId) {
    val label: StateFlow<String>
    fun run()                                            // ignored while running
}
```
The `data` lines are:
- Garmin: "Sleep, HRV, Body Battery, rides, lifts"
- Strava: "Routes, segments, PRs"
- Jarvis: "Plan changes, chat, briefings"
- Health Connect: "Weight, body fat"

- [ ] **Step 1: Write the failing tests** with fakes:
  - `sourceCards` gives the 4 cards in order, a Garmin tag of `"06:48"` (fresh) and `"7h ago"` (stale), and
    `"Never"` when null;
  - **Review focus 5:** `watchMirror = null` gives `"Unknown"`;
  - **Review focus 1:** a `savePrefs` that throws reverts the repository prefs and calls `onError("Couldn't save. Try
    again")`;
  - **Review focus 2:** two `set` calls toggling `mirrorTelegram` true→false→true send their saves in order, and the
    final repository value is `true`;
  - **Review focus 3:** `SyncNow.run()` twice calls `compute` once;
  - the labels go "Syncing…" → "Queued for Jarvis's 13:09 run" (`fired false`), and "Asked Jarvis to sync now"
    (`fired true`).
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*ConnectionsTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.** When `fired` is true, `SyncNow` refreshes once more 90 s later.
- [ ] **Step 4: Run** `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(core): connections cards, settings saver and sync now`.

### Task 2: Connections screen

**Files:**
- Create: `app/.../ui/connections/ConnectionsScreen.kt`
- Modify: `app/.../ui/AppNav.kt` (render `Pushed.Connections`); `app/.../AppGraph.kt` (`prefsSaver`, `syncNow`)

- [ ] **Step 1: Build the screen:**
  - back, the title "Connections", and one line: "Jarvis syncs Garmin and Strava every 3 hours. Huginn reads what
    it stores.";
  - the 4 cards;
  - the two `Switch` rows, the km/mi segmented control, and the fenix row (text only);
  - a Sync now outlined button with a rotating icon while running (static under "remove animations").
- [ ] **Step 2: Check on the phone:** the toggles persist across a restart, and units change everywhere (Review
  focus 4).
- [ ] **Step 3: Run** `./gradlew :core:test`, push, and check that CI is green.
- [ ] **Step 4: Commit** `feat(app): Connections screen`.
