# Huginn: motion and richer Trends — design

Date: 2026-12-05. Builds on `2026-12-04-huginn-design.md` (the Huginn app as shipped).

## Why

The owner finds the app "static and boring": every screen draws once and sits still. They also
want the Trends screen to answer four questions it can't answer today:

1. **What drags my readiness down?**
2. **Am I keeping my habits?** (the daily checklist)
3. **How good is the forecast?**
4. **How is my body trending?** (Body Battery, weight)

Success is opening the app and feeling it respond: the dial sweeps, lines draw, bars fill. On
Trends, the owner can see at a glance why good days are good and bad days are bad.

## Goals

- Subtle, watch-like motion across the app, in keeping with the dark, rugged sports-watch look.
- A Trends screen with:
  - a range switch;
  - touch-and-drag inspection;
  - new charts, a hit rate and plain-language insight cards.
- A hexagon chart of the six stats on Stats.
- An in-app banner when a stat levels up.

## Non-goals

- No widget changes. Glance widgets can't animate, and the widget was just made clean.
- No new server work. All of it can be done with what the app can already read; see Constraints.
- No sound.
- No new add-ons (libraries).

## Anti-goals: failure even if it works

- **Flashy or bouncy motion.** Bounces, glows, particles and anything slower than about 0.6 s
  break the sports-watch look. Motion should feel like a watch face settling, not a game.
- **Motion that slows the owner down.** Taps must work while things are still animating. Ticks
  must never wait on an animation.
- **Insight cards that overclaim.** A card built on too few days, or on a tiny difference,
  is worse than no card.
- **Cluttered charts.** The clean-widget feedback ("too much text crammed in") applies here too.

## Constraints (found during recon)

- **Stack.**
  - Native Kotlin, with Compose for the app screens and Glance for the widget.
  - Logic lives in `:core` (pure Kotlin/JVM, unit-tested). Android UI lives in `:app` and is
    verified only by CI, because this environment has no Android SDK.
  - Builds reach the phone through the `preview` release link.
- **History.** `huginn_days` holds 83 days today (2026-09-14 → 2026-12-05). The app already
  reads it directly (`SupabaseHuginnApi`, `limit(days)`, newest first). A 90-day range only
  needs `days = 90`; no server change.
- **Weigh-ins.**
  - They live in `viking_docs`: `coll = 'weights'`, `doc_id` = date, and
    `data = {date, kg}`.
  - RLS (row-level security) lets the signed-in owner read their own rows
    (`viking_docs_own_select`). So the app can read weigh-ins directly, with **no SoloLeveling
    change**. This replaces the "server change" mentioned in chat.
  - Today there is exactly **one** weigh-in (97.4 kg, 2026-10-20). The Health Connect →
    Arboleaf sync hasn't delivered any yet (its on-phone check is still pending). The weight
    chart must look right with 0, 1 or a few points.
- **Level-ups.** The server emits `level_up` and `overall_level_up` events, which are already
  turned into notifications. Stats rows carry `level`. StatCard also carries `progress`
  (0..1 toward the next level).
- **Day data.** Each day row has these `metrics`: `hrv`, `rhr`, `sleepH`, `bodyBattery`
  (all nullable). It also has `readiness` (score, band), `forecast` (made that day, for
  tomorrow) and `checklist` (items with `done`).
- **Zones.** Low < 50, Moderate 50–74, Ready ≥ 75 (`Band.MODERATE_MIN`, `Band.READY_MIN`).
- **Branch.** Work continues on `claude/serene-archimedes-xmijhj`. The widget changes are
  already on it, not yet merged to `main`.

## Approaches considered

1. **Built-in Compose animation, plus extending our own Canvas charts (chosen by the owner).**
   - No new add-ons, and the look stays fully under our control.
   - Synced touch-and-drag across every chart is natural, because we draw every chart.
2. **A chart add-on for Trends.** Rejected:
   - It brings its own look, which we'd have to fight.
   - It has no synced scrubbing across several charts, so we'd build that ourselves anyway.
3. **An animation-file add-on (Lottie-style) for level-ups.** Rejected: overkill for subtle
   motion, and it adds design assets someone has to make.

## Delivery

The work ships in two preview builds, each linked to the owner when CI publishes it:

- **Update 1 — motion:** everything in "Motion" below, plus the hexagon chart and the level-up
  banner.
- **Update 2 — Trends:** everything in "Trends" below.

Once the owner is happy with both, one PR brings the branch (widget changes included) into
`main`.

## Motion (Update 1)

Owner's decisions:
- subtle and watch-like;
- replay every time a screen opens;
- quick fade between tabs;
- banner for level-ups;
- light haptics.

| Where | What happens | Feel |
|---|---|---|
| Tab switch (Today / Stats / Trends) | Old screen fades out, new fades in | ~200 ms |
| Today: readiness dial | Arc sweeps from 0 to the score; numeral counts up in step; zone bar marker slides to its spot | ~600 ms, ease-out |
| Today: forecast card number | Counts up | same as dial |
| Today: checklist tick | Box pops (scale ~1 → 1.15 → 1), tick mark appears; label dims | ~150 ms; light haptic tick |
| Trends: every line | Draws left to right; rings fade in after the line | ~600 ms |
| Stats: XP bars | Fill from empty to their value, slightly staggered top to bottom | ~500 ms |
| Stats: level numerals | Count up from 0 | in step with bars |
| Stats: hexagon | Shape grows from the centre to its value | ~600 ms |
| Level-up | Banner slides down from the top, e.g. "STRENGTH reached level 4"; stays ~3 s, then slides away; tap dismisses | stronger haptic |

Rules:
- **Replay.** Opening animations replay every time a screen is shown. When new data arrives
  while a screen is open, values animate **from the old value to the new one**; they don't
  restart from 0.
- **No blocking.** Taps work mid-animation. Ticks are sent immediately; the animation is
  cosmetic.
- **System setting.** Honour the system "Remove animations" setting: with it on, things appear
  in their final state.
- **Haptics.** Use the platform haptic feedback (no vibrate permission needed): a light tick on
  checklist ticks, a stronger one on level-up.

### Hexagon (Stats screen, above the cards)

- Six axes in the app's stat order: Strength, Endurance, Recovery, Discipline, Physique, Order.
  Each is labelled with its short tag (STR, END, REC, DIS, PHY, ORD).
- Each axis value is `level + progress` (progress toward the next level, 0..1). So the shape
  shows differences even while levels are equal. All six are level 3 right now; with level
  alone the shape would be a plain hexagon.
- The outer ring of the scale is the highest value rounded up to the next whole level, with a
  minimum of 5. Faint rings mark each whole level.
- The amber fill is semi-transparent, with an amber outline. Fading stats get a muted corner
  dot (the cards already mark fading).

### Level-up banner

- **Detection is in-app.** Whenever a new snapshot replaces the previous one (cached → fresh at
  launch, or any refresh while open), compare each stat's `level`, and the overall level.
- **One banner per stat that went up.** If several stats went up, banners queue one after
  another.
- The notification path stays as it is. The banner only adds the in-app moment.
- **First run.** On first launch after install there is no previous snapshot, so no banner.

## Trends (Update 2)

Owner's decisions:
- 7 / 30 / 90-day switch;
- touch-and-drag inspection;
- readiness line coloured by zone;
- new: Body Battery chart, weight chart, forecast hit rate, a habit line, plain-language driver
  cards.
- The owner did **not** pick the checklist calendar grid.

### Screen order, top to bottom

1. **Range switch:** `7D · 30D · 90D`, default 30D, remembered between visits.
2. **Readout strip.**
   - At rest it shows the range label.
   - While dragging it shows the touched day's date and every chart's value for that day,
     e.g. `Tue 2 Dec · Readiness 58 (fcst 61) · HRV 27 · Sleep 6.8h · RHR 62 · BB 54 · 97.1 kg`.
3. **Readiness chart.**
   - Same as now: zone backdrop, line, and forecast rings.
   - The line is now coloured by zone: green, amber or red according to where it is. A vertical
     gradient with hard stops at 75 and 50 does this exactly.
   - Forecast rings are hidden at 90D, where they would clutter.
4. **Hit rate line**, under the readiness chart. For example: `Forecast: off by 6 on average ·
   60% within 5 points`.
5. **Driver cards.** Zero to three cards; see below.
6. **Small charts:** HRV, Sleep (h), Resting HR, Body Battery, Weight (kg). Each shows its
   latest value on the right, as now.
7. **Habit line.** For example: `Checklist: 5-day streak · 82% done in this range`.

### Touch and drag

- Long-press or drag on **any** chart puts a vertical hairline on the same day on **every**
  chart, and fills the readout strip.
- Releasing clears both. The drag snaps to whole days.
- The screen must not scroll while dragging. A vertical swipe that starts without a press still
  scrolls the page.

### Definitions (pure functions in `:core`, unit-tested)

- **Fetch.** The app always fetches 90 days, so ranges switch instantly and the cards have
  enough data. The range switch only slices what is shown.
- **Hit rate** over the shown range.
  - Pairs: the forecast stored on day D−1 (whose `forDate` = D) against the actual readiness on
    D. Pairs missing either side are skipped.
  - Output: mean absolute miss (rounded) and the share of pairs within ±5 points.
  - With fewer than 3 pairs, show `Forecast: not enough days yet`.
- **Habit line** over the shown range.
  - `% done` = ticked items ÷ all items, across days that have a checklist.
  - A day **counts** toward the streak when at least 80% of its items are done.
  - The streak counts back from yesterday. Today joins once it reaches 80%, so the streak
    doesn't drop to 0 every morning.
- **Driver cards.** These are always computed from all 90 fetched days, not the shown range,
  for stability.
  - For each factor, split days into two groups and compare their mean readiness:
    - Sleep: < 6 h vs ≥ 7 h.
    - HRV: below vs at-or-above the owner's own median over the 90 days.
    - Resting HR: above vs at-or-below its median.
    - Body Battery: below vs at-or-above its median.
  - Show a card only when **each group has at least 5 days** and the means differ by **at
    least 5 points**.
  - Show at most 3 cards, biggest difference first.
  - Wording, e.g.: `After 7h+ sleep your readiness averages 68. Under 6h: 51.` and `When HRV is
    below your usual (28), readiness averages 54 vs 66.`
  - With no qualifying factor, show one quiet line: `No clear pattern yet — needs more days.`
- **Weight.**
  - Read `viking_docs` (`coll = 'weights'`) for the fetched 90-day window.
  - Plot each weigh-in on its date. Points are joined by a line when there are 2 or more.
  - Latest kg on the right.
  - With none in range: `No weigh-ins in this range`.
  - Weigh-ins are part of the cached snapshot, so Trends works offline like the rest.
- **Gaps.** Missing days stay gaps, as now.

## Left to the builder

- Exact easing curves and durations, within the feel above.
- How the readout strip lays out on narrow screens. It can wrap to two lines.
- Where the range choice is remembered (DataStore is the natural place).
- How the zone colours are drawn on the line, if a cleaner technique than the gradient exists.
- How level-up detection is wired to the snapshot flow, as long as cached → fresh at launch
  triggers it and first install does not.

## Calls made by Claude (not asked)

- Weight is read straight from `viking_docs` (no server change), because RLS already allows it.
- Hexagon values use `level + progress`, so the shape isn't a plain hexagon while levels are
  equal.
- On a tick, the label dims and the row stays on Today. It does not fade away: Today keeps
  showing ticked items, as it does now.
- Forecast rings are hidden at 90D.
- The streak threshold is 80% of items, and the streak counts from yesterday.
- Driver-card thresholds are at least 5 days per group and at least 5 points apart. Cards use
  all 90 days.
- Always fetch 90 days. This adds a little to each hourly refresh, but the rows are small.
- The system "Remove animations" setting is honoured.

## Amendment (2026-12-05, after the Health Connect check)

The owner checked Health Connect on the phone. Arboleaf writes **Weight** and **Body fat** (and blood
pressure, not wanted). Huginn reads Weight, and its 8 weigh-ins since 5 Nov arrived on the server
today. Huginn's Health Connect window starts 5 Nov 2026 (30 days before the first grant), so older
data needs Health Connect's history permission. Garmin Connect also writes to Health Connect, but
Jarvis already brings all Garmin data to the server. A new hourly "Jarvis Garmin quick sync"
scheduled task now cuts the delay from 3 h to about 1 h, so Update 2 needs no Garmin data from Health
Connect.

Update 2 adds:

- **A body-fat chart (%),** next to the weight chart and with the same look: points on their dates,
  joined by a line when there are 2 or more, and the latest value on the right. It goes in the
  readout strip too.
  - **Read on the phone (Claude's call).** Body fat is read from Health Connect on the phone
    (`BodyFatRecord`, the 90-day window) and kept in the cached snapshot. Nothing on the server uses
    body fat, so sending it there would add a SoloLeveling change and a deploy for no gain.
  - **On a failed read, keep the last values.** If a read fails (no permission, or a background
    read not allowed), the previous body-fat values are kept, not wiped.
  - **Asking for permission.** If body fat isn't allowed yet, the chart shows one button, "Allow
    body fat", which opens the Health Connect permission request.
- **History import.**
  - Huginn also asks for Health Connect's **history** permission (where the phone supports it),
    together with body fat.
  - Once it is granted, the next weight sync reads back **400 days** once and uploads them. 400 days
    is the server's `maxPastDays`, and the server ignores weigh-ins it already has.
  - After that one import, syncs go back to "since the last sync".
  - The 4 Nov weigh-in and everything older then reach the server, and the weight chart's 90 days
    fill in.
- **Permissions requested together:** weight, body fat, background read (where available) and
  history (where available). The manifest declares `READ_BODY_FAT` and `READ_HEALTH_DATA_HISTORY`.

Unchanged: weight on the server still comes from `viking_docs` (`coll = 'weights'`). Blood pressure is
out of scope. The 8,000-step checklist item is Update 3, built on the server from the `steps` that
Jarvis writes.
