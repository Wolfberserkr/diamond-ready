# Huginn: 8,000-step checklist item (Update 3) — short design

**Status:** approved by the owner on 2026-12-05 ("from today on, go with your picks").

## Intent
- Adds a daily "8,000 steps" goal to the Today checklist.
- The server ticks it automatically from the Garmin step count. That count arrives in `life_health.data.steps`
  hourly, via the Jarvis quick sync.
- It counts toward the checklist like any other item, so it feeds Discipline XP (≥ 80 % done) and the Trends
  streak.

## Decisions
- **Target:** 8,000 steps. (Owner) Read from the owner's existing `stepTarget` setting, the same goal the bot's
  evening steps nudge uses. Its default changes from 10,000 to 8,000, so there is one goal; it can be changed
  through the bot. (Review fix)
- **From today on:** the item appears only on days from **2026-12-05**. Earlier days keep their checklists, XP and
  streak unchanged when the server replays history. (Owner)
- **Group:** `training`, which the app already shows. No app update is needed. (My call)
- **Label shows progress:** `Steps 1,664 / 8,000`. The number has a thousands comma and the target is fixed. It
  refreshes with every compute (every 30 min). (My call)
- **No step data that day:** no item, rather than an unticked one. (My call)
- **Item fields:** id `steps:<date>`, `done = steps ≥ 8000`, `auto: true`, `tappable: false`. A tick request for
  it is rejected, like the other auto items. (My call)
- **Which steps count:** the `life_health` row whose `local_date` equals the checklist's day. This is the same
  matching that readiness and metrics already use. (My call)
- **Order:** right after the training item, before Fuel.

## Approaches considered
- **Server-side in SoloLeveling `checklist.ts` (chosen).**
  - One place.
  - Covers the widget and every screen.
  - Feeds XP and the streak.
  - The cut-off date lives in config.
- **New "Move" group.** Rejected for now: the app only shows the groups it knows, so this would need an app
  release as well.
- **Phone-side, from Health Connect steps.** Rejected:
  - it would not feed server XP;
  - Garmin data already reaches the server.

## Non-goals
- Steps XP for Endurance or Physique.
- Steps on past days.
- A configurable target in the app.

## Delivery
- **Branch:** a `claude/` branch in SoloLeveling.
- **Tests:** vitest (`tests/huginnChecklist.test.ts`) and the CI deno check.
- **Release:** a PR to `main`, which the owner merges. Merging deploys.
