# Huginn Update 8: Widgets and access

## Intent

The roadmap entry reads "Six-stat widget; screen-reader check". The owner said "go with your picks", so every
how-choice below is mine.

- **A six-stat widget:** the six stat levels (Strength, Endurance, Recovery, Discipline, Physique, Order) and the
  overall level on the home screen, glanceable like the Stats tab.
- **A screen-reader check:** today the app has no screen-reader labels at all. Its custom-drawn parts (the readiness
  dial, the stat hexagon, the trend charts) say nothing to TalkBack, and its animated numbers can be read mid-count.

## Goals

- A new "Huginn stats" widget at 2x2 and 4x2. A tap opens the app on the Stats tab.
- Every screen and widget reads sensibly with TalkBack. Each custom-drawn part gets one plain summary. Every tappable
  thing says what it does, and toggles and selected tabs say their state.

## Non-goals

- Changing the existing Huginn and Shift widgets beyond adding spoken descriptions.
- Font scaling, colour contrast and keyboard navigation. This update is the screen-reader pass only.
- A way to use the chart scrub (long-press and drag) with TalkBack. The spoken summary replaces it.

## Anti-goals

- Emoji anywhere (the owner's standing rule).
- Spoken text that disagrees with what is on screen, or reads a number while it is still counting up.

## Approaches

1. **Spoken text built in the core module, applied in the UI (my pick).** Pure functions in `core` make every
   sentence, so they are unit-tested like the rest of Huginn. The UI only attaches them with Compose and Glance
   semantics.
2. **Descriptions written inline in each composable.** This is quicker, but nothing is tested, and this session
   cannot run the app.
3. **Compose UI tests for semantics.** These need an emulator or Robolectric in CI, which is a new test setup for one
   update.

For the widget: **a second widget (my pick)** rather than a new size of the existing one. The existing widget's
sizes are already used for readiness and the checklist, and the owner can place both.

## Design

### Huginn stats widget

- **Content (core):** `statsWidgetContent(snapshot, signedOut)` gives:
  - six cells in the fixed order STR, END, REC, DIS, PHY, ORD, each with its level, XP progress (0..1) and fading
    flag;
  - the overall level;
  - one spoken description of the whole widget.

  Stats without a row are skipped. The texts "Sign in to Huginn" and "No data yet" match the existing widget.
- **Small (2x2, from 110 dp):** a 3x2 grid. Each cell shows the level number over its three-letter tag. A fading
  stat's tag is red, as on the Stats tab.
- **Wide (4x2, from 250 dp wide):** the overall level on the left (number over "LVL"). On the right, the 3x2 grid,
  with a thin amber XP bar under each cell.
- **Tap:** opens the app on the Stats tab (an intent extra read by MainActivity and AppNav).
- **Updates:** the widget refreshes with the existing widget, after every refresh, tick and sign-in, through one
  `updateWidgets(context)` helper.
- **Spoken:** "Huginn stats. Overall level 14. Strength 12, Endurance 9 fading, ..." Then "Opens Stats."

### Screen-reader pass

Each spoken text comes from `core/a11y/Spoken.kt`:

- **Readiness dial:** "Readiness 72 of 100, ready", plus ", calibrating" when that applies. It is read as one element,
  and never mid-count.
- **Stat card:** "Strength, level 12, 40 percent to level 13", plus ", fading" and the ETA line when shown. The tap
  action is "Details". The overall card reads "Overall level 14, 40 percent to level 15".
- **Hexagon:** one image: "Stat shape: Strength 12, Endurance 9, ...". The cards below it are the screen-reader path to
  each stat's details.
- **Readiness chart:** "Readiness, last 30 days: average 68, latest 72, lowest 51, highest 85." The range comes from the
  range switch. With no data: "Readiness, last 30 days: no data."
- **Sparklines:** "HRV, last 30 days: latest 58, lowest 49, highest 66." This uses the chart's own number format, and the
  chart's empty text when there is no data.
- **Checklist rows (Today):** checkbox role, with the state "done" or "not done", and "saving" while pending. Weigh
  items have the action "Enter weight".
- **Range switch (Trends):** each option is a tab with its selected state.
- **Level-up banner:** announced politely when it appears (a live region), with the tap action "Dismiss".
- **Widgets:**
  - Huginn widget: one description, "Readiness 72, ready. Tomorrow 65. Level 14."; checklist rows "Tick off <item>".
  - Shift widget: its visible text, as one sentence.
  - Stats widget: as above.

## Left to the builder

Exact dp and sp values follow the existing widget's height budget; the semantics APIs follow Compose and Glance as
they stand in this project.
