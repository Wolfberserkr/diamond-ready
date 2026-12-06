# Ride Weather (Update 6) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Jarvis computes the best ride window and UV/rain warnings from Open-Meteo each hour; the briefing and a Huginn Today card show them.

**Architecture:**
- Pure scoring logic lives in `supabase/functions/_shared/rideWeather.ts` (SoloLeveling).
- The life tick fetches Open-Meteo, scores it, and upserts `life_ride_weather`.
- The briefing and the agent read that table.
- Huginn reads the table into the snapshot, and the core module turns a row into card text.

**Tech Stack:** TypeScript (Deno edge functions, vitest), Supabase Postgres; Kotlin (core JVM module, kotlin.test), Jetpack Compose.

**Spec:** `docs/superpowers/specs/2026-12-06-huginn-ride-weather-design.md`

## Global Constraints

- No emoji in anything this update adds: app text, briefing lines, routine instructions.
- Open-Meteo `/v1/forecast`, Aruba 12.52, -70.03, `timeformat=unixtime`, `forecast_days=3`, `wind_speed_unit=kmh`.
- Busy: shift [start - 60 min, end + 30 min]; sleep [wind-down - 60 min, wake + 30 min]; nap [from, to].
- Daylight only: start at or after sunrise, end at or before sunset. Starts on :00 or :30, in the future.
- Penalties (each applied only above its threshold):
  - heat `2*(feels-27)`;
  - wind `1*(wind-20)`;
  - gusts `0.5*(gust-45)`;
  - UV `1.5*(uv-5)`;
  - rain `0.2*rain%`.

  The window score is the mean over its half-hour slots, and the earliest start wins a tie.
- Verdict:
  - hard: feels >= 36, gust >= 60 or rain >= 70;
  - ok: feels >= 33, avg wind >= 35, UV >= 8 or rain >= 40;
  - else good.
- Warnings:
  - UV: first..last hour with UV >= 8 on the local day, with the peak.
  - Rain: the first run, from now on, of hours with rain >= 50% on the local day, with the peak.
- Ride length: the Viking plan's ride minutes for that date when Viking is on and has one; else 60.
- Refresh at minute 7 of every hour, or when today's row is missing. A failed fetch keeps the old rows.
- Pushes go to `claude/` branches only. PRs are opened for the owner to merge.

## Review Focus

1. **Forecast missing values** (null entries, a short array, a non-JSON body): hours are skipped, and the tick doesn't throw past its own try/catch.
2. **Night shift days:** the sleep runs into midday (bed 06:00, wake 11:00). The window must start after wake + 30 min and end before the next shift's buffer.
3. **Time zones:** the window must be on the requested local date. The unixtime fields mean no local-time parsing, but the date filter uses Aruba local time.
4. **No window at all** (shift covers all daylight): the row has null ride fields, the briefing says "No daylight gap", and the app card still shows the warnings.
5. **Stale forecast:** the app shows when the forecast was fetched, and says "from yesterday" when it is older than 6 h.

---

### Task 1: Ride scoring logic (server)

**Files:**
- Create: `supabase/functions/_shared/rideWeather.ts`
- Test: `tests/rideWeather.test.ts`

**Interfaces (produces):**
```ts
export const ARUBA = { lat: 12.52, lon: -70.03 };
export function forecastUrl(lat: number, lon: number): string;
export type WxHour = { at: Date; tempC: number; feelsC: number; windKmh: number; gustKmh: number; windDeg: number; uv: number; rainPct: number };
export type Forecast = { hours: WxHour[]; days: { sunrise: Date; sunset: Date }[] };
export function parseForecast(json: unknown): Forecast;           // throws on a wrong shape; skips hours with a null value
export type Busy = { from: Date; to: Date };
export function busyTimes(plans: DayPlan[], shifts: Shift[], prefs: LifePrefs): Busy[];
export type Verdict = 'good' | 'ok' | 'hard';
export type RideWindow = { from: Date; to: Date; feelsMax: number; windKmh: number; gustMax: number; windDir: string; uvMax: number; rainMax: number; verdict: Verdict };
export function bestRide(f: Forecast, date: string, tz: string, busy: Busy[], minutes: number, now: Date): RideWindow | null;
export type Span = { from: Date; to: Date; peak: number };
export function uvSpan(f: Forecast, date: string, tz: string): Span | null;
export function rainSpan(f: Forecast, date: string, tz: string, now: Date): Span | null;
export function compass(deg: number): string;                      // 8-point: N NE E SE S SW W NW
export type RideRowDb = { local_date: string; ride_from: string | null; ride_to: string | null; ride_minutes: number; ride_code: string | null;
  verdict: Verdict | null; feels_max: number | null; wind_kmh: number | null; gust_kmh: number | null; wind_dir: string | null;
  uv_max: number | null; rain_pct: number | null; uv_from: string | null; uv_to: string | null; uv_peak: number | null;
  rain_from: string | null; rain_to: string | null; rain_peak: number | null; fetched_at: string };
export function rideRow(date: string, ride: RideWindow | null, minutes: number, code: string | null, uv: Span | null, rain: Span | null, fetchedAt: Date): RideRowDb;
export function rideLines(row: RideRowDb, tz: string): string[];
```

- [ ] **Step 1: Write tests.** Use a synthetic Open-Meteo fixture for 7-9 Dec 2026 (sunrise 06:53, sunset 18:20 local). Tests:
  - `parseForecast` reads unixtime hours and skips a null hour;
  - it throws on a missing `hourly`;
  - `compass(80) == 'E'` and `compass(350) == 'N'`;
  - on a day off, the best window is the cool, calm early morning, and it starts at or after sunrise;
  - on a night-shift day (bed 06:00, wake 11:00, shift 21:00-05:00), the window is not before 11:30 and ends by 19:00;
  - busy all daylight gives null;
  - a past start is never chosen;
  - verdict thresholds;
  - `uvSpan` gives 10:00-15:00 with peak 11;
  - `rainSpan` gives the first run of hours at 50% or more;
  - `rideLines` gives `Ride 07:00-08:30: good. Feels 29°, wind 24 km/h from E, start into it.`, `UV 8+ 10:00-15:00 (peak 11)` and `Rain likely 15:00-17:00 (70%)`, or `No daylight gap for a ride today.`;
  - no line contains an emoji.
- [ ] **Step 2: Run** `npx vitest run tests/rideWeather.test.ts`. Expected: FAIL (module missing).
- [ ] **Step 3: Implement** `rideWeather.ts` to the interfaces and the Global Constraints.
- [ ] **Step 4: Run** `npm test`. Expected: all pass.
- [ ] **Step 5: Commit** `feat(life): ride window and UV/rain warnings from Open-Meteo`.

### Task 2: Store and brief (server)

**Files:**
- Create: `supabase/migrations/0041_ride_weather.sql`
- Modify:
  - `supabase/functions/life-bot/tick.ts`
  - `supabase/functions/life-bot/agent.ts` (the `dayPlans` tool)
  - `life/routines/sync.md` §8
- Test: `tests/rideWeather.test.ts` (a `rideRefreshDue` helper)

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `export function rideRefreshDue(minute: number, hasToday: boolean): boolean` in rideWeather.ts;
  - table `life_ride_weather` with the `RideRowDb` columns plus `user_id`, `updated_at`, and PK `(user_id, local_date)`;
  - RLS: owner select.

- [ ] **Step 1: Test** `rideRefreshDue`: true at minute 7, false at 8, true at any minute without today's row.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The migration: table, RLS enabled, an owner select policy, the same grants as `life_day_plan`.
  - In tick, after the plans, `refreshRideWeather(db, userId, tz, prefs, plans, today, now, rawPrefs)`:
    - The function reads shifts.
    - When Viking is on, it reads the Viking store's `plan`/`current` days for ride minutes and code.
    - It fetches Open-Meteo and upserts today and tomorrow.
    - Everything runs inside try/catch.
  - `basicBriefing` adds `rideLines` for today's row after the Train line.
  - The agent's `dayPlans` adds `ride: string[]` per date.
  - sync.md §8 tells the routine to include those lines, as plain text with no emoji.
- [ ] **Step 4: Run** `npm test` and `npx tsc --noEmit -p supabase/functions` if configured. Otherwise rely on CI's deno-check.
- [ ] **Step 5: Commit** `feat(life): store ride weather hourly and add it to the briefing`.

### Task 3: Ride rows in the snapshot (app core and data)

**Files:**
- Modify:
  - `core/.../data/Models.kt` (`RideRow`, `Snapshot.ride`)
  - `core/.../data/Repository.kt` (keep the previous value on null)
  - `app/.../data/SupabaseHuginnApi.kt` (`rideDays(today)`)
- Test: `ModelsTest`, `RepositoryTest`

**Interfaces (produces):** `RideRow` with `@SerialName` fields matching `RideRowDb`. Every field except `localDate` and `fetchedAt` is nullable, with a default.
- [ ] **Steps:**
  - Tests: a table row decodes; an old cache without `ride` decodes; a refresh with `ride == null` keeps the previous rows.
  - Watch them fail, implement, then `./gradlew -q :core:test`.
  - Commit `feat(core): ride weather in the snapshot`.

### Task 4: Ride card text (app core)

**Files:**
- Create: `core/.../ride/RideCard.kt`
- Test: `core/src/test/.../ride/RideCardTest.kt`

**Interfaces (produces):**
- `data class RideCardText(val heading: String, val lines: List<String>, val footnote: String)`
- `fun rideCard(snapshot: Snapshot, now: Instant, zone: ZoneId): RideCardText?`

Tests:
- today's row before its window ends gives "Ride today 07:00–08:30";
- after the window ends, tomorrow's row gives "Ride tomorrow 07:30–09:00";
- a null window gives the heading "No ride window today", with the warnings still shown;
- the verdict line reads "Good · feels 29°, wind 24 km/h from E", followed by "Start into the wind" when wind >= 20;
- the UV and rain lines;
- the footnote reads "Forecast 09:07", or "Forecast from yesterday 21:07" when older than 6 h;
- no rows gives null;
- no emoji.

- [ ] **Steps:** RED, implement, GREEN, commit `feat(core): ride card text`.

### Task 5: Ride card on Today (app)

**Files:**
- Create: `app/.../ui/today/RideCard.kt`
- Modify: `TodayScreen.kt`, adding `item("ride")` after `item("sleep")`

- [ ] **Steps:** a composable styled like `SleepPlanCard`. Then `./gradlew -q :core:test`, push, check that Android CI is green, and commit `feat(app): ride card on Today`.
