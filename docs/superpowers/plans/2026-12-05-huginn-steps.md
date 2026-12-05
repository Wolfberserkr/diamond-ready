# Huginn Steps Item (Update 3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** add an auto-ticked "Steps N / 8,000" item to Huginn's daily checklist, from Garmin steps, on days
from 2026-12-05 onward.

**Architecture:** this is a server-only change in SoloLeveling.
- `life_health.data.steps` is read into `HealthDay.steps` in `store.ts`.
- `buildChecklist` in `checklist.ts` adds the item in the `training` group.
- Replay, XP and the app pick the item up without further changes.

**Tech Stack:** TypeScript (Deno edge function), vitest (`npm test`), CI `deno check`.

**Spec:** `/home/user/diamond-ready/docs/superpowers/specs/2026-12-05-huginn-steps-design.md`

**Repo / branch:** `/home/user/sololeveling` (Wolfberserkr/SoloLeveling). Branch `claude/huginn-steps` from
`origin/main`. Delivered as a PR to `main`; the owner merges, and merging deploys.

## Global Constraints

- Target **8000**. Applies from **`2026-12-05`**. Both values go in `HUGINN.checklist.steps = { target: 8000, since: '2026-12-05' }` in `config.ts`.
- **Item:**
  - id `steps:<date>`, group `training`.
  - label `Steps <n> / 8,000`, where `<n>` is rounded with a thousands comma, e.g. `Steps 1,664 / 8,000`.
  - `done = steps >= 8000`, `auto: true`, `tappable: false`.
- **No item when:** the day is before `since`, there is no health row for the date, or the row has no `steps`.
- **Placement:** right after the training item, before the Fuel items.
- No app changes. No `DELETE` statements anywhere.

## Review Focus

1. **Replay of a past day before 2026-12-05 that has steps.** No item, so past XP and streaks don't change. Test
   `noItemBeforeSince`.
2. **Steps stored as a non-number** (string/null) in `life_health`. Dropped by `store.ts`, so no item and no
   crash. Covered by the extended store test.
3. **Exactly 8000.** It counts as done. Test `exactlyTargetIsDone`.
4. **Fractional or large counts** (12345.6). The label is rounded and comma-grouped: `Steps 12,346 / 8,000`. Test
   `labelRoundsAndGroups`.
5. **A tick request for `steps:<date>`.** Rejected as not tappable. Test `stepsNotTappable`.

---

### Task 1: Steps in health input and checklist

**Files:**
- Modify: `supabase/functions/_shared/huginn/types.ts`: `HealthDay` gains `steps?: number`.
- Modify: `supabase/functions/_shared/huginn/store.ts`: `healthDay()` copies a finite `steps`.
- Modify: `supabase/functions/_shared/huginn/config.ts`: `checklist.steps`.
- Modify: `supabase/functions/_shared/huginn/checklist.ts`: `stepsItem(input, date): ChecklistItem[]`, used by
  `buildChecklist` after `trainItem`.
- Test: `tests/huginnChecklist.test.ts`, `tests/huginnStore.test.ts`.

**Interfaces:**
- Produces: `ChecklistItem` `{ id: 'steps:<date>', group: 'training', label, done, auto: true, tappable: false }`.

- [ ] **Step 1: Write the failing tests.**
  - Checklist tests use `D = '2026-12-05'` and `health: [{ date: D, steps }]`:
    - `stepsItem`: steps 1664 gives `{ id: 'steps:2026-12-05', group: 'training', label: 'Steps 1,664 / 8,000', done: false, auto: true, tappable: false }`.
    - `exactlyTargetIsDone`: steps 8000 gives `done: true`.
    - `labelRoundsAndGroups`: steps 12345.6 gives `Steps 12,346 / 8,000`.
    - `noItemBeforeSince`: a health row on 2026-12-04 with 9000 steps, checklist for 2026-12-04, gives no `steps:` item.
    - `noItemWithoutSteps`: no health row, or a row without steps, gives no item.
    - `orderAfterTraining`: with a training item and steps, ids start `['train:D', 'steps:D', 'fuel:…']`.
    - `stepsNotTappable`: `tickWrites('steps:2026-12-05', true, …)` throws `/not tappable/`.
  - Store test: the existing `maps life_health data …` expectation now includes `steps: 9000`. Add a row with
    `steps: '9000'`; it maps without `steps`.
- [ ] **Step 2: Run and see them fail.**
  - Run: `npx vitest run tests/huginnChecklist.test.ts tests/huginnStore.test.ts`
  - Expected: the new tests FAIL, with no steps item and no `steps` on HealthDay.
- [ ] **Step 3: Implement.**
  - Format with `Math.round(n).toLocaleString('en-US')`.
  - The `since` guard is a string comparison `date < since`.
- [ ] **Step 4: Run and see them pass.**
  - Run: `npm test`, then `deno check --no-config --node-modules-dir=none supabase/functions/huginn/index.ts`
    (if deno is available; otherwise CI).
  - Expected: all PASS.
- [ ] **Step 5: Commit.** Message: `feat(huginn): auto-ticked 8,000-step checklist item from Garmin steps`.
  Then push and open a PR to `main`.
