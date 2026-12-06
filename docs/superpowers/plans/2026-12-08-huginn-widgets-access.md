# Widgets and access (Update 8) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A six-stat home-screen widget, and TalkBack descriptions for every screen and widget.

**Architecture:** Pure text builders in `core` (`core/a11y/Spoken.kt` and `core/widget/StatsWidgetContent.kt`),
attached in the app through Compose `semantics` and Glance `semantics`. A new `StatsWidget` (Glance) joins the
existing widget updates.

**Tech Stack:** Kotlin core (kotlin.test), Compose, Glance 1.1.1.

**Spec:** `docs/superpowers/specs/2026-12-08-huginn-widgets-access-design.md`

## Global Constraints

- No emoji in any text this update adds.
- Stat order STR, END, REC, DIS, PHY, ORD (`STAT_ORDER`); progress uses `statCards`/`overall` from `StatsMapping.kt`.
- Wide widget from 250 dp wide; small from 110 dp.
- Spoken numbers are final values, never animated ones.
- Process: push to `claude/` branches only, then open PRs for the owner to merge.

## Review Focus

1. **A snapshot with only some stat rows, or no `all` row:** the widget and the spoken text skip what is missing, and
   nothing throws.
2. **Signed out or no data:** the stats widget shows the same texts as the existing widget.
3. **Charts with gaps (null values) or a single point:** the summaries ignore nulls, and with no values they read the
   empty text.
4. **The Stats-tab extra on a relaunch:** a widget tap with the app already open switches to Stats, and a normal
   launch still opens Today.
5. **Widget refresh:** the stats widget updates everywhere the Huginn widget does.

---

### Task 1: Spoken texts (core)

**Files:** create `core/.../a11y/Spoken.kt` and `core/src/test/.../a11y/SpokenTest.kt`.

**Produces:**
- `dialSpoken(r: Readiness): String`
- `statSpoken(card: StatCard, etaLine: String?): String`
- `overallSpoken(card: StatCard): String`
- `hexagonSpoken(cards: List<StatCard>): String`
- `seriesSpoken(label: String, range: String, values: List<Double?>, fmt: String, empty: String): String`
- `readinessChartSpoken(range: String, values: List<Int?>): String`
- `checkState(done: Boolean, pending: Boolean): String`

**Tests:**
- "Readiness 72 of 100, ready"; with calibrating, "..., calibrating"; an unknown band uses the band for the score.
- "Strength, level 12, 40 percent to level 13, fading. Level 13 in about 5 days" (the ETA line passed through).
- "Overall level 14, 40 percent to level 15"
- "Stat shape: Strength 12, Endurance 9, ..."
- "HRV, last 30 days: latest 58, lowest 49, highest 66" with format `%.0f`. Nulls are ignored. With no values, the
  empty text: "HRV, last 30 days: No weigh-ins in this range" style.
- "Readiness, last 30 days: average 68, latest 72, lowest 51, highest 85"; "no data".
- `checkState`: "done", "not done", "saving".
- No emoji.

**Commit:** `feat(core): spoken descriptions`

### Task 2: Stats widget content (core)

**Files:** create `core/.../widget/StatsWidgetContent.kt` and its test.

**Produces:**
- `data class StatCell(val tag: String, val level: Int, val progress: Float, val fading: Boolean)`
- `data class StatsWidgetContent(val signedOut: Boolean, val hasData: Boolean, val cells: List<StatCell>, val overall: Int?, val description: String)`
- `fun statsWidgetContent(s: Snapshot?, signedOut: Boolean): StatsWidgetContent`
- `fun isWide(widthDp: Int): Boolean` (true from 250)

**Tests:**
- Six rows plus "all": six cells in order, with the tags STR..ORD, the levels, progress and fading.
- The description is "Huginn stats. Overall level 14. Strength 12, Endurance 9 fading, ... Opens Stats."
- Missing rows are skipped, and with no "all" row the overall level is null.
- Signed out gives the description "Sign in to Huginn".
- A null snapshot, or no stats, gives `hasData` false and the description "Huginn stats. No data yet".
- Width 249 is not wide; 250 is.

**Commit:** `feat(core): stats widget content`

### Task 3: Stats widget (app)

**Files:**
- create `widget/StatsWidget.kt`, `widget/StatsWidgetReceiver.kt`, `res/xml/stats_widget_info.xml` and a
  `stats_widget_description` string;
- add the manifest receiver;
- create `widget/WidgetUpdates.kt` with `suspend fun updateWidgets(context: Context)`, used where
  `HuginnWidget().updateAll` is called today;
- modify `MainActivity` and `AppNav` to take the `EXTRA_TAB` ("tab") extra: "stats" selects tab 1, read in `onCreate`
  and `onNewIntent`.

**Steps:** build, push, Android CI green, then commit `feat(app): six-stat widget`.

### Task 4: Screen-reader pass (app)

**Files:**
- `ReadinessDial.kt`, `StatsScreen.kt` and `StatHexagon.kt`;
- `TrendCharts.kt` and `TrendsScreen.kt`, passing the range label;
- `TodayScreen.kt` (checklist rows) and `LevelUpBanner.kt`;
- `HuginnWidget.kt`, `ShiftWidget.kt` and `StatsWidget.kt`, using Glance `semantics { contentDescription }`.

**Steps:** build, push, Android CI green, then commit `feat(app): screen-reader descriptions`.
