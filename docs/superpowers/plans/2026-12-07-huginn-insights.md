# Insights (Update 7) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Possible-illness warning, heat acclimation level and personal patterns, computed in Huginn's replay and shown in Telegram and the app.

**Architecture:**
- The pure `supabase/functions/_shared/huginn/insights.ts` (SoloLeveling) runs inside `compute()`.
- `compute()` writes `huginn_insights`, and `illness_watch` becomes a Huginn event.
- The app reads the row into the snapshot. The core module turns it into text for Today, the Ride card and Trends.

**Tech Stack:** TypeScript (vitest, Deno), Postgres; Kotlin core (kotlin.test), Compose.

**Spec:** `docs/superpowers/specs/2026-12-07-huginn-insights-design.md`

## Global Constraints

- No emoji in anything this update adds, including the `illness_watch` Telegram text.
- **Illness:**
  - baseline: the median of local dates today−30..today−3, with at least 14 values per metric;
  - signs: RHR at least +5 bpm, HRV at least −15 %, respiration at least +1.0/min;
  - the latest health day is today or yesterday;
  - `watch` needs 2 or more signs; `calibrating` when fewer than 2 metrics have a baseline.
- **Heat:**
  - a hot ride is at least 20 min with feelsC of 30 or more;
  - dose = `min(min,90)/60 × clamp((feelsC−27)/6,0,1)`;
  - weight 1 for 0–7 days, falling linearly to 0 at 21 days;
  - level = `min(100, round(10 × Σ))`;
  - status: low below 35, building below 70, else acclimated; unknown when rides exist but none in 21 days has feelsC.
- **Patterns:**
  - window of 90 days, at least 5 days in each group;
  - minimum gaps: sleep 0.5 h, HRV 3 ms, readiness 5 points.
- **Process:** pushes go to `claude/` branches only, and PRs are opened for the owner to merge.

## Review Focus

1. **Missing metrics** (no respiration yet, gaps in history): the status is `calibrating` or the sign is simply absent; nothing throws.
2. **The latest health day being 2+ days old:** no warning from stale data.
3. **Rides without feelsC** (older rides): `unknown`, not `low`.
4. **Night-shift date mapping:** the HRV "after a night shift" date is the local date the shift ends.
5. **The warning repeating:** once per date (event unique key), and never sent during planned sleep.

---

### Task 1: Possible illness (server)

**Files:** create `supabase/functions/_shared/huginn/insights.ts` and `tests/huginnInsights.test.ts`; modify `types.ts` (`HealthDay.resp?: number`).

**Produces:**
- `type Sign = { metric: 'rhr'|'hrv'|'resp'; delta: number; text: string }`
- `type Illness = { status: 'watch'|'clear'|'calibrating'; date: string|null; signs: Sign[] }`
- `illnessCheck(health: HealthDay[], today: string): Illness`
- `illnessText(signs: Sign[]): string`

**Tests:**
- 30 normal days, then today with RHR +7, HRV −22 % and resp +1.4: `watch`, with the 3 signs and their texts.
- Only one sign: `clear`.
- 10 days of history: `calibrating`.
- No respiration ever: `watch` is still possible from RHR plus HRV.
- The latest day is 2 days old: `clear`, with date null.
- The text is exactly `Possible illness: resting HR +7 bpm, HRV -22%, breathing +1.4/min vs your normal. Rest, drink more, keep training easy today.`
- No emoji.

**Steps:** RED, implement, GREEN (`npx vitest run tests/huginnInsights.test.ts`, then `npm test`), commit `feat(huginn): possible-illness check`.

### Task 2: Heat acclimation (server)

**Files:** `insights.ts`, its test, and `viking/logic.ts` (`RideDoc.feelsC?`, `tempC?`).

**Produces:** `type Heat = { level: number; status: 'low'|'building'|'acclimated'|'unknown'; hotRides: number; text: string; advice: string|null }` and `heatAcclimation(rides: RideDoc[], today: string): Heat`.

**Tests:**
- No rides: level 0, `low`.
- Five 60-min rides at 33 °C in the last week: level 50, `building`, "5 hot rides in 2 weeks".
- Ten 90-min rides at 35 °C: 100, `acclimated`.
- A ride 14 days old counts half.
- A ride 21 or more days old counts nothing.
- A 15-min ride doesn't count.
- feels 29: dose 1/3, and it isn't a hot ride.
- Rides in 21 days but none with feelsC: `unknown`.
- Low status gives the advice.
- The exact texts.

**Steps:** RED, implement, GREEN, commit `feat(huginn): heat acclimation from ride temperatures`.

### Task 3: Personal patterns (server)

**Files:** `insights.ts` and its test.

**Produces:** `type Pattern = { id: 'sleepByShift'|'hrvAfterNight'|'hrvAfterHardRide'|'readinessBySleep'; text: string; detail: string }` and `patterns(input: HuginnInput, days: DayRow[], today: string): Pattern[]`.

**Tests:** one fixture per pattern showing it appears with the exact sentence, plus:
- too few days hides it;
- a small gap hides it;
- days older than 90 are ignored;
- night-shift HRV uses the date the shift ends.

**Steps:** RED, implement, GREEN, commit `feat(huginn): personal patterns`.

### Task 4: Store, event and routine (server)

**Files:**
- create `supabase/migrations/0042_huginn_insights.sql`;
- modify `store.ts` (`healthDay` reads `respiration` into `resp`; compute upserts `huginn_insights`);
- modify `events.ts` (`illness_watch` in `diffEvents` and `eventText`);
- modify `life/routines/sync.md` (respiration, ride `tempC`/`feelsC` with a 21-day fill-in);
- tests in `huginnStore.test.ts` / `huginnInsights.test.ts`.

**Produces:**
- `insightsFor(input: HuginnInput, result: ComputeResult): { illness: Illness; heat: Heat; patterns: Pattern[] }`
- an `illness_watch` event, with payload `{ signs: Sign[] }`, sendAfter `quietUntil`.

**Tests:**
- `healthDay` maps `respiration` to `resp`.
- `diffEvents` emits `illness_watch` when watching for today and not on the first run.
- `eventText` gives the plain illness text.

**Steps:** RED, implement, GREEN, push, server CI green, commit `feat(huginn): store insights and send the illness warning`.

### Task 5: Insights in the snapshot (app)

**Files:** `Models.kt` (`InsightsRow` and nested types; `Snapshot.insights`), `Repository.kt`, `SupabaseHuginnApi.kt`, `ModelsTest`, `RepositoryTest`.

**Tests:** a table row decodes, an old cache decodes, and a failed read keeps the previous value.

**Commit:** `feat(core): insights in the snapshot`.

### Task 6: Insight texts (app core)

**Files:** create `core/.../insights/InsightText.kt` with tests; modify `NewEvents.kt` (`illness_watch`).

**Produces:**
- `illnessCard(snapshot, now, zone): IllnessCard?` (`title`, `lines`)
- `heatLines(snapshot): List<String>`
- `patternLines(snapshot): List<Pair<String,String>>`

**Tests:**
- The card shows when `watch` is for today or yesterday, and is null otherwise.
- The heat lines and the advice.
- The pattern pairs, with the fallback sentence.
- The notification title and body.
- No emoji.

**Commit:** `feat(core): insight texts`.

### Task 7: UI (app)

**Files:**
- `ui/today/IllnessCard.kt`;
- `TodayScreen.kt`, adding `item("illness")` after `why`;
- `RideCard.kt`, adding the heat lines;
- `TrendsScreen.kt`, adding a "Patterns" section before the habit line.

**Steps:** build, push, Android CI green, commit `feat(app): illness card, heat line and patterns`.
