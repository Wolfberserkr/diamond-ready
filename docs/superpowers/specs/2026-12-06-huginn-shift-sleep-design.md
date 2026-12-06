# Huginn: Shift sleep (Update 5) — design

**Status:** approved by the owner on 2026-12-06, with one rule: no emoji. The owner picked the features and the approach: Huginn shows Jarvis's
plan, and the nap and caffeine rules live on the server so Telegram and the app always agree. Everything marked
*(my call)* is mine; the owner said "go with your picks".

## Intent
- The owner works rotating shifts (afternoons, doubles, nights). Jarvis already plans each day's bedtime, wake time
  and some naps, and sends Telegram nudges, but Huginn shows none of it.
- This update brings the plan into Huginn and helps the owner act on it: see the next sleep, nap and caffeine
  cut-off; get a countdown to lights out; set the alarm in one tap; let the phone go quiet and grey for sleep.
- First real test: Sunday's double (13:00–03:30) into Monday's night (21:00–05:00).

## Features (owner's picks)
1. **Sleep plan on Today**: Jarvis's plan, plus a new nap rule and a caffeine cut-off.
2. **Wind-down countdown** in the notification shade: "Lights out in 45 min".
3. **One-tap alarm** for the planned wake time (and the end of a nap).
4. **Do Not Disturb** during planned sleep and naps.
5. **Grayscale screen** during wind-down and sleep.
6. **Next-shift widget**: "Next shift in 3h 20m".
7. **A Norse proverb each morning** on Today.

## Copy rule (owner)
- **No emoji** in anything this update adds: app screens, notifications, widgets, the proverb and the Telegram
  line. Jarvis's existing messages are left as they are.

## Non-goals
- Changing how Jarvis picks bedtime and wake time (only the nap and caffeine rules are added).
- A settings screen (the few switches live in a sheet on the plan card).
- Editing the plan or the roster from Huginn.
- Light plan, meal timing, sleep debt (other ideas on the list).

## Anti-goals
- The app and Telegram disagreeing about a time.
- An alarm that fails to ring because of Huginn's Do Not Disturb.
- Huginn turning Do Not Disturb or grayscale back on after the owner switched it off.

## Server (SoloLeveling)

### Plan rules, in `planDay` (`_shared/lifeLogic.ts`)
- **New nap rule** *(my call, proposed to the owner)*: on a night shift that follows a night or a late double
  (`cameOffNight`), when there are ≥ 8 h between the planned wake and the shift start, plan a 90-minute nap that
  ends 3 h before the shift starts. Monday: wake 11:30, shift 21:00 → nap 16:30–18:00.
  - The existing first-night nap (start − 6 h to start − 3.5 h) is unchanged.
- **Caffeine cut-off** *(my call)*: `caffeineBy = bedAt − 6 h` on every plan. New pref `caffeineCutoffHours`,
  default 6, clamped 3–12, read like the other prefs.
- **Wind-down time** is already `bedAt − windDownMinutes` (default 45). It is now stored, so the app uses the same
  moment Jarvis does.

### Storage
- Migration `0040_day_plan_sleep.sql`, additive only: `life_day_plan` gains `caffeine_by timestamptz` and
  `wind_down_at timestamptz`, both nullable. No deletes.
- The tick's upsert writes both. Jarvis rewrites the plans every 15 minutes, so the new rules reach the coming days
  within 15 minutes of the deploy.

### Telegram
- The morning briefing gains `Last caffeine HH:MM` for the coming sleep (plain text, no emoji).
- The new nap gets Jarvis's existing nap nudge with no change.

### Effects that come for free
- Huginn's forecast already adds planned nap hours, so Monday's forecast improves with the new nap.

## Which sleep is "next"
- A plan row for day D holds the sleep that *ends* on D: `bed_at` is the night before (or the morning after a
  night shift), `wake_at` is on D.
- **Next sleep** = the earliest plan row from today to today + 2 whose `wake_at` is after now. Its `bed_at`,
  `wind_down_at`, `wake_at` and `caffeine_by` drive the card, countdown, alarm, DND and grayscale. *(my call)*
- **Next nap** = any plan row with `nap_to` after now, earliest first.
- Monday's night shift: the row for Tuesday has bed 06:00, wake 11:00, so the card on Monday evening shows lights
  out 06:00 and last caffeine 00:00.

## App (diamond-ready)

### Data
- `fetchSnapshot` also reads, under the owner's existing RLS:
  - `life_day_plan` rows from today − 1 to today + 3: `local_date, shift_kind, wake_at, bed_at, nap_from, nap_to,
    wind_down_at, caffeine_by`;
  - `life_shifts`, confirmed, with `ends_at` after now, the first 10 by `starts_at`: `starts_at, ends_at, kind`.
- Both go into `Snapshot` (`plans`, `shifts`, default empty, so old caches decode). A failed read keeps the previous
  values, like the XP ledger. The widget and alarms work from the cached snapshot when offline.
- Pure logic in `:core` (`SleepPlan.kt`): `nextSleep`, `nextNap`, `nextShift`, the card lines, the countdown text,
  the proverb pick. Unit-tested, with the Monday case as a fixture.

### Today: plan card *(my call: below readiness and metrics, above the forecast)*
```
SLEEP PLAN                       Night shift 21:00–05:00
Nap             16:30–18:00          [Alarm 18:00]
Last caffeine   00:00
Lights out      06:00 · wake 11:00   [Alarm 11:00]
                                     [Sleep options]
```
- The shift line comes from the next shift that starts before the next sleep's bedtime, if any.
- Past items drop off (a nap that has ended disappears).
- No plan rows: "No plan from Jarvis yet." and nothing is scheduled.

### One-tap alarm
- `AlarmClock.ACTION_SET_ALARM` with hour, minutes, the label "Huginn: wake" or "Huginn: nap" and
  `EXTRA_SKIP_UI`. Permission `com.android.alarm.permission.SET_ALARM` (normal, no prompt).
- Offered only when the time is within 24 h, because the intent sets the next occurrence of that clock time.
- After it's set: "Alarm set for 11:00." If no clock app handles the intent: "Couldn't set the alarm. Set it for
  11:00 in your clock app."

### Wind-down countdown
- At `wind_down_at`, an ongoing notification on a new channel "Sleep" (default importance, silent):
  - title `Lights out at 06:00 · wake 11:00`;
  - a system countdown chronometer to `bed_at` (it updates itself, no app wake-ups);
  - text `Screens off, cool room. Last caffeine was 00:00.`;
  - action **Not tonight**, which skips tonight's DND and grayscale and removes the notification;
  - it times out at `bed_at`.
- The same notification channel can be turned off in Android settings; Sleep options also has a switch.

### Do Not Disturb and grayscale (Android modes)
- Two app-owned automatic rules *(my call)*:
  - **Huginn wind-down**, `wind_down_at` → `bed_at`: no notification filtering; grayscale on Android 15+.
  - **Huginn sleep**, `bed_at` → `wake_at`, and each nap: Do Not Disturb. **Alarms always ring**; calls from starred
    contacts and repeat callers come through *(my call, for emergencies)*; grayscale and dark theme on Android 15+.
- Turned on and off with `setAutomaticZenRuleState` (Android 10+). On Android 9 the DND and grayscale switches are
  hidden.
- Both rules need "Do Not Disturb access", granted once in Android settings; Sleep options opens that page, and
  the DND and grayscale switches stay off until it's granted.
- "Not tonight" applies to one sleep (keyed by its plan date), not to later ones.
- If the owner turns a Huginn mode off by hand, Huginn leaves it off until the next scheduled start.

### Scheduling
- Exact alarms (`AlarmManager.setExactAndAllowWhileIdle`) at wind-down, bed, wake, nap start and nap end.
  Permission `USE_EXACT_ALARM` (granted automatically on Android 13+; the app is sideloaded, so Play's policy for
  that permission doesn't apply) and `SCHEDULE_EXACT_ALARM` with `maxSdkVersion 32`.
- Rescheduled after every snapshot refresh, after boot (`BOOT_COMPLETED`), and after the time or timezone changes.
  Scheduling is idempotent: the same plan produces the same alarms.
- A plan that changes (roster change) moves the alarms. A mode that is on when its period disappears is switched off.

### Sleep options sheet
- Switches, all persisted in DataStore:
  - Wind-down countdown (default on);
  - Do Not Disturb during sleep and naps (default on once access is granted);
  - Grayscale during wind-down and sleep (default on; shown on Android 15+ only).

### Next-shift widget (second widget, Glance)
- Small (2×1) and wide (4×1) sizes.
- Before a shift: `Next shift in 3h 20m` / `Night · 21:00–05:00`. More than 24 h away: `Next shift Wed 13:00`.
- During a shift: `On shift · ends in 2h 10m`.
- No upcoming shifts: `No shifts in the next 2 weeks`.
- Updated every 15 minutes while a shift is within 24 h, and exactly at each shift's start and end. Tapping it
  opens Today.

### Norse proverb
- One line under the date on Today, muted.
- About 100 lines from the *Hávamál*, Bellows' 1923 translation (public domain). The text is copied verbatim from a
  source copy of that translation, never from memory; lines may be trimmed at a stanza's natural break.
- Pick: `index = (epochDay × 37) mod n`, with 37 coprime to n, so it's stable for the day and no line repeats
  within n days. Built into the app; no network.

## Approaches considered
- **App reads Jarvis's plan, rules on the server (chosen by the owner).** One plan; Telegram and the app agree.
- **App computes its own plan from the shift start.** Rejected: it can contradict Jarvis's nudges.
- **Serve the plan through `huginn_days`.** Rejected *(my call)*: `life_day_plan` is already readable by the owner,
  and copying it adds a second place for it to go stale.
- **DND only, via `setInterruptionFilter`.** Rejected: it flips the owner's own DND and can't add grayscale. App
  modes leave the owner's settings alone and show up named in Android's modes list.

## Risks to check during build
- Device effects (grayscale) on an app-owned rule with no notification filtering: confirm Android 15 accepts it; if
  not, wind-down gets grayscale only together with the sleep rule.
- Some clock apps ignore `EXTRA_SKIP_UI`; that's acceptable (the clock app opens with the time filled in).

## Delivery
- **SoloLeveling:** branch `claude/huginn-shift-sleep`; vitest for the nap and caffeine rules and the briefing
  line; CI `deno check`; PR to `main` for the owner to merge (merging deploys and runs the migration).
- **diamond-ready:** `:core` tests, CI, a final review, then a PR to `main`.
- Server first; the app treats missing columns as null, so the order isn't fragile.
