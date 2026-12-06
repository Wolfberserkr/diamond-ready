# Huginn Shift Sleep (Update 5) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** bring Jarvis's sleep plan into Huginn, with a new nap rule, a caffeine cut-off, a wind-down countdown,
one-tap alarms, Do Not Disturb and grayscale modes, a next-shift widget and a daily proverb.

**Architecture:**
- **Server (SoloLeveling):** `planDay` gains the nap and caffeine rules. `life_day_plan` stores `caffeine_by` and
  `wind_down_at`. The briefing gets a plain caffeine line.
- **`:core`:** pure, tested logic: which sleep, nap and shift are next; card and widget text; the alarm schedule;
  the proverb pick.
- **`:app`:** reads `life_day_plan` and `life_shifts`; renders the card; schedules exact alarms that post the
  countdown and switch two app-owned Android modes; adds a second Glance widget.

**Tech Stack:** TypeScript/Deno + vitest (server); Kotlin, kotlinx.serialization, supabase-kt 3.2.6, Compose,
Glance, AlarmManager, `NotificationManager` automatic zen rules (app).

**Spec:** `docs/superpowers/specs/2026-12-06-huginn-shift-sleep-design.md`

## Global Constraints

- **No emoji** in anything this update adds: app text, notifications, widgets, proverbs, the Telegram line.
- Times are shown as 24 h `HH:mm` in the device's zone (Aruba, UTC−4, no DST).
- **Nap rule:** night shift, `cameOffNight`, `start − wakeAt ≥ 8 h` → nap `start − 4.5 h` to `start − 3 h`
  (90 min, ending 3 h before the shift). The first-night nap is unchanged.
- **Caffeine:** `caffeineBy = bedAt − caffeineCutoffHours`; pref default 6, clamped 3–12.
- **Wind-down:** `bedAt − windDownMinutes` (existing `windDownAt`). In the app, a null `wind_down_at` falls back to
  `bed_at − 45 min`.
- **Next sleep** = earliest plan row from today to today + 2 whose `wake_at` is after now. **Next nap** = earliest
  row with `nap_to` after now.
- Alarms ring through Huginn's DND; starred contacts and repeat callers come through.
- Migration is additive only. No `DELETE` statements anywhere.
- Old snapshot caches must still decode (`plans`, `shifts` default empty).
- Server repo: `/home/user/sololeveling`, branch `claude/huginn-shift-sleep`. App repo: this one, branch
  `claude/serene-archimedes-xmijhj`. Each ships as a PR to `main` for the owner to merge.

## Review Focus

1. **Server not deployed yet** (plan rows without `caffeine_by` / `wind_down_at`). The card hides the caffeine
   line; the countdown uses `bed_at − 45 min`. Test `missingNewColumns` (Task 4).
2. **Opening the app while already asleep or mid-wind-down**, and the hourly refresh after the owner switched a
   mode off by hand. A period that never started starts now; one that already started is left alone. Tests
   `insidePeriodStartsNow`, `manualOffStaysOff` (Task 5).
3. **Roster change after alarms are set.** The same plan always gives the same alarm ids, and a vanished period
   gives a stop action. Test `scheduleIsDeterministic`, `vanishedPeriodStops` (Task 5).
4. **"Not tonight"** skips one sleep only. Test `skipIsPerSleep` (Task 5).
5. **A shift in progress** shows "On shift · ends in 2h 10m", not a negative countdown. Test `shiftInProgress`
   (Task 4).

---

### Task 1: Server: nap and caffeine rules

**Files:**
- Modify: `supabase/functions/_shared/lifeLogic.ts` (`LifePrefs`, `DEFAULT_PREFS`, `readPrefs`, `DayPlan`, `planDay`)
- Test: `tests/life.test.ts` (`describe('day plan')`)

**Interfaces:**
- Produces: `LifePrefs.caffeineCutoffHours: number`; `DayPlan.caffeineBy: Date` (always set);
  `caffeineLine(next: DayPlan | undefined, tz: string): string | null` returning `Last caffeine HH:MM` or null.

- [ ] **Step 1: Write the failing tests**
  - `back-to-back night after a double gets a 90-minute nap`: prev `shift('2026-12-06','13:00','03:30','2026-12-07')`,
    shift `('2026-12-07','21:00','05:00','2026-12-08')` → bed `04:30`, wake `11:30`, nap `16:30`–`18:00`.
  - Update `back-to-back nights sleep straight after the shift`: wake 13:00, shift 21:00 is exactly 8 h → nap
    `16:30`–`18:00` (replaces `toBeUndefined`).
  - `no extra nap when the gap is under 8 h`: `readPrefs({ sleepHours: 10 })` with the same back-to-back case →
    wake 15:00 → `napFrom` undefined.
  - `first night nap unchanged`: the existing test still passes (15:00–17:30).
  - `caffeine cut-off is 6 h before bed`: morning-shift case (bed 19:30) → `hhmm(p.caffeineBy, TZ) === '13:30'`;
    `readPrefs({ caffeineCutoffHours: 8 })` → `11:30`; `readPrefs({ caffeineCutoffHours: 20 })` → back to 6.
  - `caffeineLine`: a plan with bed 06:00 → `'Last caffeine 00:00'`; `undefined` → `null`;
    `/\p{Extended_Pictographic}/u` does not match.
  - Update `readPrefs ignores junk` expectation to include `caffeineCutoffHours: 6`.
- [ ] **Step 2: Run** `npx vitest run tests/life.test.ts`. Expected: the new tests fail.
- [ ] **Step 3: Implement.** `caffeineBy` is computed once at the end for every branch (wrap the returns or set it
  in a helper). `caffeineLine` formats with the existing `hhmm`.
- [ ] **Step 4: Run** `npm test`. Expected: all pass.
- [ ] **Step 5: Commit** `feat(life): nap before a night that follows nights, and a caffeine cut-off`.

### Task 2: Server: store the times and tell Telegram

**Files:**
- Create: `supabase/migrations/0040_day_plan_sleep.sql`:
  `alter table public.life_day_plan add column if not exists caffeine_by timestamptz, add column if not exists wind_down_at timestamptz;`
- Modify: `supabase/functions/life-bot/tick.ts`:
  - `refreshPlans` upsert writes `caffeine_by` and `wind_down_at: windDownAt(p, prefs)`;
  - `basicBriefing(db, userId, tz, plan, today, next?: DayPlan)` pushes `caffeineLine(next, tz)` after the nap
    line when non-null; the caller passes the plan dated `addDays(today, 1)`.
- Modify: `supabase/functions/life-bot/agent.ts`: the `dayPlans` tool output selects `caffeine_by` and adds
  `caffeine: loc(p.caffeine_by)`.
- Test: existing suite; CI `deno check` for `life-bot/index.ts` and `huginn/index.ts`.

- [ ] **Step 1: Implement** the three edits and the migration.
- [ ] **Step 2: Run** `npm test` and, if available, `deno check --no-config --node-modules-dir=none supabase/functions/life-bot/index.ts`. Expected: pass.
- [ ] **Step 3: Commit** `feat(life): store caffeine and wind-down times; caffeine line in the briefing`.
- [ ] **Step 4: Push** `claude/huginn-shift-sleep`, wait for CI green, open a PR to `main` (owner merges; merging
  deploys and applies the migration).

### Task 3: Core: plan and shift data

**Files:**
- Modify: `core/.../data/Models.kt`, `core/.../data/Repository.kt`, `core/.../data/HuginnApi.kt` (KDoc)
- Modify: `app/.../data/SupabaseHuginnApi.kt` (reads)
- Test: `core/.../data/ModelsTest.kt`, `core/.../data/RepositoryTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class PlanRow(@SerialName("local_date") val localDate: String, @SerialName("shift_kind") val shiftKind: String? = null, @SerialName("wake_at") val wakeAt: String, @SerialName("bed_at") val bedAt: String, @SerialName("nap_from") val napFrom: String? = null, @SerialName("nap_to") val napTo: String? = null, @SerialName("wind_down_at") val windDownAt: String? = null, @SerialName("caffeine_by") val caffeineBy: String? = null)`
  - `@Serializable data class ShiftRow(@SerialName("starts_at") val startsAt: String, @SerialName("ends_at") val endsAt: String, val kind: String = "")`
  - `Snapshot(..., plans: List<PlanRow>? = null, shifts: List<ShiftRow>? = null)`: null = not loaded. Repository
    keeps the previous value when the fetched one is null, like `xp`.
- App reads (each in its own try, null on failure):
  - `life_day_plan` columns above, `local_date` from today − 1 to today + 3 (today = the newest `huginn_days`
    date), ordered by `local_date`;
  - `life_shifts` `starts_at, ends_at, kind`, `status = confirmed`, `ends_at > now`, ordered by `starts_at`, limit 10.

- [ ] **Step 1: Write the failing tests:** `oldCacheWithoutPlansDecodes`; `planRowDecodesNullNewColumns`;
  `failedPlanReadKeepsPrevious` and `failedShiftReadKeepsPrevious` in RepositoryTest (fake API returns null).
- [ ] **Step 2: Run** `./gradlew -q :core:test`. Expected: compile failure.
- [ ] **Step 3: Implement** models, repository merge, and the two reads in `SupabaseHuginnApi.fetchSnapshot`.
- [ ] **Step 4: Run** `./gradlew -q :core:test`. Expected: pass.
- [ ] **Step 5: Commit** `feat(core): sleep plans and shifts in the snapshot`.

### Task 4: Core: sleep plan logic and text

**Files:**
- Create: `core/.../sleep/SleepPlan.kt`
- Test: `core/.../sleep/SleepPlanTest.kt` (fixture: the Monday rows from the spec, zone `America/Aruba`)

**Interfaces:**
- Produces:
  - `data class Sleep(val date: String, val windDown: Instant, val bed: Instant, val wake: Instant, val caffeineBy: Instant?)`
  - `data class Nap(val date: String, val from: Instant, val to: Instant)`
  - `data class Shift(val start: Instant, val end: Instant, val kind: String)`
  - `fun nextSleep(plans: List<PlanRow>, now: Instant): Sleep?`
  - `fun nextNap(plans: List<PlanRow>, now: Instant): Nap?`
  - `fun nextShift(shifts: List<ShiftRow>, now: Instant): Shift?` (a shift in progress counts)
  - `data class PlanLine(val label: String, val value: String, val alarm: LocalTime?)`
  - `data class PlanCard(val heading: String?, val lines: List<PlanLine>)`
  - `fun planCard(snapshot: Snapshot, now: Instant, zone: ZoneId): PlanCard?` (null when `plans` is null or empty)
  - `fun countdownTitle(s: Sleep, zone: ZoneId): String` → `Lights out at 06:00 · wake 11:00`
  - `fun countdownText(s: Sleep, zone: ZoneId): String` → `Screens off, cool room. Last caffeine was 00:00.` (the
    second sentence only when `caffeineBy` is set)
  - `fun shiftWidgetText(shift: Shift?, now: Instant, zone: ZoneId): Pair<String, String>`
- Copy (exact):
  - heading: `Night shift 21:00–05:00` from the next shift starting before the next sleep's bed; capitalised kind
    + ` shift`; null when none.
  - lines, in order, each only when in the future: `Nap` / `16:30–18:00` (alarm at nap end); `Last caffeine` /
    `00:00`; `Lights out` / `06:00 · wake 11:00` (alarm at wake).
  - `alarm` is set only when that time is within 24 h of now.
  - widget: `Next shift in 3h 20m` + `Night · 21:00–05:00`; more than 24 h: `Next shift Wed 13:00` + same second
    line; in progress: `On shift · ends in 2h 10m` + same; none: `No shifts in the next 2 weeks` + `""`.
- [ ] **Step 1: Write the failing tests:** `mondayCard` (now Mon 14:00: heading, three lines, alarms 18:00 and
  11:00); `napGoneAfterItEnds` (now 18:30); `caffeineGoneAfterCutoff` (now Tue 00:30); `missingNewColumns`
  (null `caffeine_by`/`wind_down_at`: no caffeine line, `windDown = bed − 45 min`); `asleepStillShowsCurrentSleep`
  (now Tue 07:00 → wake 11:00); `noPlansGivesNull`; `alarmOnlyWithin24h`; `countdownCopy`; `shiftCountdown`
  (`Next shift in 3h 20m`); `shiftFarAway`; `shiftInProgress`; `noShifts`; `noEmoji` over every string produced.
- [ ] **Step 2: Run** `./gradlew -q :core:test`. Expected: compile failure.
- [ ] **Step 3: Implement.** Durations as `Xh Ym`, minutes floored; `0h 45m` reads `45m`.
- [ ] **Step 4: Run** `./gradlew -q :core:test`. Expected: pass.
- [ ] **Step 5: Commit** `feat(core): sleep plan card, countdown and shift widget text`.

### Task 5: Core: alarm schedule

**Files:**
- Create: `core/.../sleep/SleepSchedule.kt`
- Test: `core/.../sleep/SleepScheduleTest.kt`

**Interfaces:**
- Consumes: Task 4's `Sleep`, `Nap`, `nextSleep`, `nextNap`.
- Produces:
  - `data class SleepPrefs(val countdown: Boolean = true, val dnd: Boolean = true, val grayscale: Boolean = true)`
  - `enum class SleepAction { COUNTDOWN, WINDDOWN_ON, WINDDOWN_OFF, SLEEP_ON, SLEEP_OFF }`
  - `data class SleepAlarm(val id: Int, val action: SleepAction, val at: Instant, val date: String)`
  - `fun sleepAlarms(plans: List<PlanRow>, now: Instant, prefs: SleepPrefs, skipped: Set<String>, started: Set<String>): List<SleepAlarm>`
  - `fun periodKey(action: SleepAction, date: String): String` (e.g. `sleep:2026-12-08`, `nap:2026-12-07`,
    `winddown:2026-12-08`). The app records a period's key in `started` when its ON action fires.
- Rules:
  - For the next sleep: COUNTDOWN and WINDDOWN_ON at wind-down, WINDDOWN_OFF and SLEEP_ON at bed, SLEEP_OFF at wake.
  - For the next nap: SLEEP_ON at `from`, SLEEP_OFF at `to`.
  - WINDDOWN_* only when `prefs.grayscale`; SLEEP_* only when `prefs.dnd`; COUNTDOWN only when `prefs.countdown`.
  - A sleep whose `date` is in `skipped` gives only its OFF actions (so a mode already on is switched off).
  - An ON action whose period already started but hasn't ended is returned with `at = now`, unless its key is in
    `started` (it already fired, so a mode the owner switched off by hand stays off). Future OFF actions are always
    returned.
  - `id` = a stable hash of `action` and the period kind (sleep or nap) only, so a changed plan replaces the same
    alarms rather than adding new ones.
- [ ] **Step 1: Write the failing tests:** `mondaySchedule` (now Mon 14:00: nap ON 16:30, OFF 18:00; countdown and
  wind-down ON 05:15 Tue; wind-down OFF and sleep ON 06:00; sleep OFF 11:00); `insidePeriodStartsNow` (now Tue
  06:30 → SLEEP_ON at now, SLEEP_OFF 11:00); `prefsGateActions`; `skipIsPerSleep` (skip Tue: no Tue ON actions; the
  nap is unaffected); `scheduleIsDeterministic` (same input twice → equal lists; shifting bed by an hour keeps ids);
  `vanishedPeriodStops` (no plans → empty list; the app then cancels and switches modes off); `manualOffStaysOff`
  (now Tue 06:30, `started` holds `sleep:2026-12-08` → no SLEEP_ON, SLEEP_OFF 11:00 still returned).
- [ ] **Step 2: Run** `./gradlew -q :core:test`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew -q :core:test`. Expected: pass.
- [ ] **Step 5: Commit** `feat(core): sleep alarm schedule`.

### Task 6: Core: daily proverb

**Files:**
- Create: `core/.../today/Proverbs.kt`
- Test: `core/.../today/ProverbsTest.kt`

**Interfaces:**
- Produces: `val PROVERBS: List<String>`; `fun proverbFor(date: LocalDate): String`.
- Content: about 100 lines from Bellows' 1923 *Hávamál* (Poetic Edda), taken verbatim from a fetched copy of that
  translation (e.g. sacred-texts.com `neu/poe/poe04.htm`), never from memory. Trim only at stanza punctuation; at
  most 220 characters each; no stanza numbers, brackets or emoji. Keep a comment naming the source and stanza
  numbers.
- Pick: `PROVERBS[((date.toEpochDay() * 37) mod n + n) mod n]`; `n` must not be a multiple of 37.
- [ ] **Step 1: Write the failing tests:** `sameAllDay`; `noRepeatWithinN` (n consecutive days → n distinct);
  `lengthAndCharacters` (≤ 220, no emoji, no `[`); `countAtLeast90`; `nCoprimeWith37`.
- [ ] **Step 2: Run** `./gradlew -q :core:test`. Expected: compile failure.
- [ ] **Step 3: Implement** after fetching the source text.
- [ ] **Step 4: Run** `./gradlew -q :core:test`. Expected: pass.
- [ ] **Step 5: Commit** `feat(core): a Hávamál line each day`.

### Task 7: App: Today card, alarms button, proverb, Sleep options

**Files:**
- Create: `app/.../ui/today/SleepPlanCard.kt`, `app/.../ui/today/SleepOptionsSheet.kt`,
  `app/.../sleep/SleepPrefsStore.kt` (DataStore: the three switches and `skipped` dates, pruned to the last 7 days)
- Modify: `app/.../ui/today/TodayScreen.kt` (proverb under the as-of line, muted; card below metrics, above the
  forecast), `AndroidManifest.xml` (`com.android.alarm.permission.SET_ALARM`)

- Behaviour:
  - Alarm button label `Alarm 11:00`; fires `AlarmClock.ACTION_SET_ALARM` with `EXTRA_HOUR`, `EXTRA_MINUTES`,
    `EXTRA_MESSAGE` (`Huginn: wake` / `Huginn: nap`), `EXTRA_SKIP_UI = true`; snackbar `Alarm set for 11:00.`;
    `ActivityNotFoundException` → `Couldn't set the alarm. Set it for 11:00 in your clock app.`
  - No plan: card body `No plan from Jarvis yet.`
  - `Sleep options` opens the sheet: switches `Wind-down countdown`, `Do Not Disturb during sleep and naps`,
    `Grayscale during wind-down and sleep` (hidden below Android 15; DND and grayscale hidden below Android 10).
    Without DND access, the DND and grayscale switches show off with a `Grant access` button opening
    `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`.
  - Any switch change calls `SleepScheduler.reschedule` (Task 8).
- [ ] **Step 1: Implement.**
- [ ] **Step 2: CI green.**
- [ ] **Step 3: Commit** `feat(app): sleep plan card, one-tap alarms and the daily proverb`.

### Task 8: App: countdown, modes and scheduling

**Files:**
- Create: `app/.../sleep/SleepScheduler.kt` (`reschedule(context)`: reads cached snapshot, prefs, `skipped` and
  `started` (DataStore, pruned to 7 days), calls `sleepAlarms`, sets each with `setExactAndAllowWhileIdle` and a `PendingIntent` whose request code is the alarm
  `id`, cancels known ids not in the list, and switches modes off when their period vanished),
  `app/.../sleep/SleepAlarmReceiver.kt` (performs an action), `app/.../sleep/SleepModes.kt` (creates or updates
  the two rules, sets their state), `app/.../sleep/SleepBootReceiver.kt` (`BOOT_COMPLETED`, `TIME_SET`,
  `TIMEZONE_CHANGED` → `reschedule`)
- Modify: `RefreshWorker.kt` and app start (`HuginnApp.onCreate`) call `reschedule`; `AndroidManifest.xml`
  (receivers; `USE_EXACT_ALARM`; `SCHEDULE_EXACT_ALARM` with `maxSdkVersion="32"`;
  `ACCESS_NOTIFICATION_POLICY`; `RECEIVE_BOOT_COMPLETED`).

- Modes (Android 10+ for state; rules created with `AutomaticZenRule`):
  - `Huginn wind-down`: `INTERRUPTION_FILTER_ALL`; on Android 15+ `ZenDeviceEffects` grayscale.
  - `Huginn sleep`: `INTERRUPTION_FILTER_PRIORITY` with a `ZenPolicy` allowing alarms, starred-contact calls and
    repeat callers, and nothing else; on Android 15+ grayscale and dark theme; type `TYPE_BEDTIME` on 15+.
  - Rule ids stored in DataStore; recreated if the system lost them. State changes via
    `setAutomaticZenRuleState` with `Condition(uri, summary, STATE_TRUE/STATE_FALSE)`.
  - If the wind-down rule with filter ALL is rejected on a device, fall back to applying grayscale only through the
    sleep rule (spec risk) and log it.
- Countdown notification: channel id `sleep`, name `Sleep`, `IMPORTANCE_DEFAULT`, silent; `setOngoing(true)`,
  `setUsesChronometer(true)`, `setChronometerCountDown(true)`, `setWhen(bed)`, `setTimeoutAfter(bed − now)`;
  title/text from Task 4; action `Not tonight` → adds the sleep's date to `skipped`, cancels the notification,
  calls `reschedule` (which switches the wind-down mode off).
- [ ] **Step 1: Implement.**
- [ ] **Step 2: CI green.**
- [ ] **Step 3: Commit** `feat(app): wind-down countdown and sleep modes`.

### Task 9: App: next-shift widget

**Files:**
- Create: `app/.../widget/ShiftWidget.kt` (Glance; small 2×1 and wide 4×1 via `SizeMode.Responsive`; text from
  `shiftWidgetText`; tap opens `MainActivity`), `app/.../widget/ShiftWidgetReceiver.kt`,
  `app/src/main/res/xml/shift_widget_info.xml` (label `Next shift`, `updatePeriodMillis="0"`)
- Modify: `SleepScheduler.reschedule` also sets inexact alarms to update the widget every 15 min while a shift is
  within 24 h, plus exact ones at the next shift's start and end; `RefreshWorker` updates it with the other widget;
  `AndroidManifest.xml` registers the receiver.
- [ ] **Step 1: Implement.**
- [ ] **Step 2: CI green.**
- [ ] **Step 3: Commit** `feat(app): next-shift widget`.

### Task 10: Review and ship

- [ ] Final whole-branch review (most capable model) of both repos' diffs against the spec; fix Critical and
  Important findings, promote cheap minors.
- [ ] App PR to `main`; both PRs left for the owner to merge. Report the preview APK link and the one-time steps
  (Do Not Disturb access, adding the widget).
