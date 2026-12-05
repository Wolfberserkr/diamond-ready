# Huginn: stat detail sheets (Update 4) — design

**Status:** the owner delegated ideas and design ("I trust you to come up with ideas and the design… When done,
review and push to main"). Every decision below is my call unless marked.

## Intent
- Stats is currently a scoreboard: it shows levels but not why or what to do.
- Tapping a stat should explain:
  - what feeds it;
  - where its XP actually came from lately;
  - the few concrete things that would level it fastest, grounded in the owner's own last 30 days and not
    generic advice.

## Entry points
- Tap a stat row (Strength…Order).
- Tap the hexagon near a corner. The nearest axis by angle from the centre opens that stat.
- Overall LVL has no sheet. It is the sum of the six, and the six sheets explain it.

## The sheet (ModalBottomSheet, scrollable)
1. **Header:**
   - name and `LVL n`;
   - the XP bar;
   - `N XP to LVL n+1 · next level ~10 Dec` (the ETA only when the server gives one);
   - when fading, a red line: `Fading: no XP for N days. It loses 1% a day until you earn some.`
2. **What it tracks:** one line per stat, e.g. Recovery = "Sleep, HRV and calm nights."
3. **Earns XP:** the server's XP rules for this stat, as lines like `+15 per night at your sleep target`. The
   values mirror SoloLeveling `HUGINN.xp`.
4. **Last 30 days:** one row per source with count and XP, e.g. `HRV in range · 25× · +250`. Sources the stat
   offers but that earned nothing show as `0×` in grey: the gap is the point. Decay shows as `Fading · −7.7`. A
   total line closes the section.
5. **How to level up:**
   - up to 3 personal tips, chosen by rules from the 30-day ledger and the snapshot history, biggest untapped
     XP first;
   - then 2 standing tips for the stat.

## Data
- The ledger `huginn_xp` (`local_date, stat, amount, source, ref`) is readable by the owner under RLS.
- `fetchSnapshot` reads rows dated from 30 days before the newest day on, into `Snapshot.xp` (default empty, so old
  caches decode).
- A failed read gives "not loaded" (null), not an empty list. The repository keeps the previous ledger, and with
  none the sheet says history isn't loaded and gives no personal tips. (Review fix)
- **Window:** the last 30 days ending at today's row. `D` = history rows in that window (fewer when data is
  short).
- Server source names:
  - str: `gym`, `pr`;
  - end: `ride`, `z2`, `bench`;
  - rec: `sleep`, `hrv`, `calm_sleep`;
  - dis: `cycle`, `checklist`, `deload`;
  - phy: `weigh_in`, `waist`, `toward`, `checkpoint`;
  - ord: `task`;
  - any stat: `decay`.
- An unknown source is shown with its raw name.

## Personal tip rules (D = days in window, W = max(1, round(D/7)))
- **STR:**
  - gym count < 3·W: `N gym sessions in the last D days. Each is +40; one more a week adds about +170 a month.`
  - pr count = 0: `No personal records lately. Add a rep or a little weight to one main lift each session; every PR is +20.`
  - otherwise: `P personal records (+20 each). Keep nudging reps or weight up.`
- **END:**
  - always: `N rides and M zone-2 minutes. Each zone-2 minute is +1 on top of +15 per ride: an hour easy in zone 2 is worth up to +75.`
    M = the z2 XP sum.
  - bench = 0: `Re-test a benchmark ride: beating your last result is +40.`
- **REC:**
  - sleep < D/2: `Sleep target met on n of D nights. It's the biggest lever here: +15 a night.`
  - hrv < D/2: `HRV in range on n of D days (+10 each). Easy days, alcohol-free evenings and a steady bedtime help most.`
  - calm_sleep < D/4: `Calm sleep (sleep stress under 20) on n nights (+5 each). A cool, dark room and no screens or food in the last hour lower it.`
- **DIS:**
  - checklist days (amount > 0) < D/2: `The checklist reached 80% on n of D days (+10 each).`
  - most-missed items in the window, from the history checklists (see the Follow-up for tasks and weigh-in):
    - items present on ≥ 5 days with a miss rate ≥ 50%;
    - the top 2 by misses;
    - copy: `Most missed: Water 3.5 L (22 of 25 days), Supplements (18 of 25 days).`
  - cycle: `n training-cycle sessions done (+20 each). Follow the plan's day as written to keep them coming.`
- **PHY:**
  - weigh-ins < weeks judged (ISO weeks; see the Follow-up): `Weighed in n of the last W weeks. One weigh-in a week is +25.`
  - waist = 0: `No waist measurement lately: one a week is +10.`
- **ORD:**
  - open tasks on today's checklist > 0: `M open tasks on today's list, +10 each.`
  - always: `N tasks done in the last D days.`
- **Fading (any stat):** this goes first:
  `This stat is fading. Earn any XP to stop the 1% daily loss: <the stat's quickest source>.`
- **Personal tips:** at most 3. A rule's condition decides whether its tip shows. Order follows the lists above.

## Standing tips (2 per stat)
- **STR:**
  - Log every set in THE SYSTEM: PRs are found from logged sets.
  - Sleep and protein drive strength: tick your meals so the Protein item fills itself.
- **END:**
  - Keep easy rides truly easy. Z2 only counts at HR 115–135.
  - Rides sync from Garmin; no logging needed.
- **REC:**
  - On night shifts, protect one long sleep block plus a short pre-shift nap.
  - Keep wake time steady on days off too.
- **DIS:**
  - Overdue tasks count against the 80% every day: finish or reschedule them.
  - Deload weeks count: no hard rides that week is +15.
- **PHY:**
  - Weigh at the same time and in the same conditions; the trend matters, not single readings.
  - Log waist weekly in THE SYSTEM.
- **ORD:**
  - Break big tasks into ones you can finish in a day.
  - Clear overdue tasks first; they stay on the list.

## Approaches considered
- **App-side, from the ledger (chosen).** No server change, and the data is already readable. Tips are pure
  functions in `:core`, unit-tested.
- **Server-generated tips.** Rejected: it would need a deploy and API changes for text that is only ever shown in
  the app.
- **LLM-written tips.** Rejected: cost, latency, and no network on a bad day. Rule tips are reliable and tied to
  the real numbers.

## Non-goals
- Editing anything from the sheet.
- An overall-level sheet.
- Notifications.
- Tips for the widget.

## Delivery
- `:core` tests and CI.
- A fresh final review.
- Then merge to `main`, as the owner asked.

## Follow-up (deferred minors fixed)
- **Weigh-in tip:** judged by ISO week, the way the server grants weigh-ins. The weeks counted are those wholly
  inside the window, plus the current week once it has a weigh-in. There is no tip before a whole week has ended.
- **Most missed:** tasks are pooled as "Open tasks": a day with any open task is a miss.
  - The weekly weigh-in stays out: it is unticked until that week's weigh-in day even for someone who weighs in
    every week. The Physique sheet covers it. (Review fix)
- **Endurance copy:** "up to +75", since zone-2 minutes depend on the ride's actual HR.
- **Hexagon taps:** only on the shape or its labels. The centre and the empty space beside it do nothing.
- **Sheet state:** the open sheet survives rotation. A stat whose row disappears closes the sheet for good.
- **Hint:** "Tap a stat…" only shows when there are stats.
- **Robustness:** a bad `last_xp_date` no longer crashes the sheet.
- **Level cap:** level 100 reads "Max level".
