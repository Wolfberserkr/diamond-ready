# Huginn Stat Details (Update 4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** tapping a stat (row or hexagon corner) opens a sheet with:
- what feeds it;
- the XP rules;
- the last 30 days of XP by source;
- personal and standing tips.

**Architecture:**
- `:core`:
  - `XpRow` and `Snapshot.xp`;
  - a pure `statDetail(...)` that builds every line of text from the snapshot, unit-tested.
- `:app`:
  - reads `huginn_xp` in `fetchSnapshot`;
  - the Compose sheet;
  - tap targets.

**Tech Stack:** Kotlin, kotlinx.serialization, supabase-kt, Compose Material3 `ModalBottomSheet`.

**Spec:** `docs/superpowers/specs/2026-12-05-huginn-stat-details-design.md`. All copy and rules come verbatim
from there.

## Global Constraints

- **Window:** 30 days ending at today's row (`snapshot.today.localDate`). D = history rows dated inside it.
  W = max(1, round(D/7)).
- **XP values** (mirror the server `HUGINN.xp`):
  - str gym 40, pr 20;
  - end ride 15, z2 1/min, bench 40;
  - rec sleep 15, hrv 10, calm_sleep 5;
  - dis cycle 20, checklist 10, deload 15;
  - phy weigh_in 25, toward 20, waist 10, checkpoint 100;
  - ord task 10.
- **Decay:** 1% a day after 7 idle days; phy after 14.
- **Formatting:** XP rounded to the nearest whole number, with a sign (`+250`, `−8`). Negative uses the true
  minus `−`.
- **Tip limits:** at most 3 personal tips, plus exactly 2 standing tips.
- **Failures:** a failed `huginn_xp` read gives an empty list, never a failed snapshot.
- **Old cache:** an old cache without `xp` decodes.

## Review Focus

1. **Empty ledger** (new install or failed read). The sheet still shows rules and standing tips, the 30-day rows
   at 0×, and no crash. Test `emptyLedger`.
2. **Short history** (D < 7). W is at least 1 and there is no divide-by-zero. Test `shortHistory`.
3. **Unknown source string from the server.** It is shown with the raw name. Test `unknownSourceShownRaw`.
4. **A stat with no row in `huginn_stats`.** The sheet is not offered (the row isn't drawn). The hexagon tap maps
   only to drawn axes.
5. **Tapping the hexagon centre exactly.** Any axis is fine, with no NaN crash. `atan2(0, 0)` is 0.

---

### Task 1: Core: XP ledger model and stat detail builder

**Files:**
- Modify: `core/.../data/Models.kt`: `XpRow`, `Snapshot.xp`.
- Create: `core/.../ui/StatDetail.kt`.
- Test: `core/.../ui/StatDetailTest.kt`, `core/.../data/ModelsTest.kt` (old cache).

**Interfaces:**
- Produces:
  - `@Serializable data class XpRow(@SerialName("local_date") val localDate: String, val stat: String, val amount: Double, val source: String, val ref: String = "")`
  - `Snapshot(..., xp: List<XpRow> = emptyList())`
  - `data class SourceLine(val label: String, val count: Int, val xp: String, val muted: Boolean)`
  - `data class StatDetail(val key: String, val name: String, val level: Int, val progress: Float, val toNext: String, val fading: String?, val tracks: String, val earns: List<String>, val recent: List<SourceLine>, val total: String, val tips: List<String>, val standing: List<String>)`
  - `fun statDetail(key: String, snapshot: Snapshot, k: Int = 25): StatDetail?` returns null when the stat has no
    row.
  - `toNext`: `"N XP to LVL n+1"`, plus `" · next level ~10 Dec"` when there is an ETA.

- [ ] **Step 1: Write the failing tests.**
  - `ModelsTest.oldCacheWithoutXpDecodes`.
  - `StatDetailTest`:
    - `recoverySleepTipFirst`: 30 rows, sleep 3×, hrv 25×, calm 1×. Tips start with
      `Sleep target met on 3 of 30 nights. It's the biggest lever here: +15 a night.`; the hrv tip is absent;
      the calm tip is present.
    - `recentRowsIncludeZeroSources`: STR with gym only shows a `PR` row `0×`, muted.
    - `decayRow`: an ord decay of −7.65 gives the row `Fading`, xp `−8`.
    - `totalSumsWindowOnly`: rows older than 30 days are excluded.
    - `strTips`
    - `endTips`
    - `disMostMissed`: the copy matches the spec format.
    - `phyWeighInTip`
    - `ordOpenTasks`
    - `fadingTipFirst`
    - `toNextText`: for k=25, level 5 at 900 xp, end = 25·5·8 = 1000, so `100 XP to LVL 6 · next level ~10 Dec`.
    - `emptyLedger`
    - `shortHistory`
    - `unknownSourceShownRaw`
    - `noRowGivesNull`
    - `atMostThreeTips`
- [ ] **Step 2: Run them and see them fail.**
  - Run: `./gradlew -q :core:test`
  - Expected: compile failure.
- [ ] **Step 3: Implement** the builder, the copy table and the rules from the spec.
- [ ] **Step 4: Run them and see them pass.**
  - Run: `./gradlew -q :core:test`
  - Expected: pass.
- [ ] **Step 5: Commit** `feat(core): stat detail builder from the XP ledger`.

### Task 2: App: ledger read, sheet, tap targets

**Files:**
- Modify: `app/.../data/SupabaseHuginnApi.kt`. Read `huginn_xp` with `local_date >= newest day − 30`, ordered
  by `local_date`. On failure, use an empty list.
- Create: `app/.../ui/stats/StatDetailSheet.kt`: a `ModalBottomSheet` with the sections from the spec. It reuses
  `XpBar` (made `internal`).
- Modify: `StatsScreen.kt`. Rows become clickable, and `var open by remember { mutableStateOf<String?>(null) }`
  drives the sheet.
- Modify: `StatHexagon.kt`. Add `onAxis: (Int) -> Unit`, driven by `detectTapGestures`: the nearest axis index by
  angle, `-PI/2` at the top, clockwise.

- [ ] **Step 1: Implement.**
- [ ] **Step 2: CI green.**
- [ ] **Step 3: Commit** `feat(app): stat detail sheets with XP history and tips`.
