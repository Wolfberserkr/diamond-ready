package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.data.XpRow
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatDetailTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 5)
    private fun d(back: Int) = today.minusDays(back.toLong()).toString()
    private fun days(n: Int, checklist: (Int) -> List<ChecklistItem> = { emptyList() }) = List(n) { DayRow(d(it), checklist = checklist(it)) }
    private fun xp(stat: String, source: String, times: Int, amount: Double, startBack: Int = 0) =
        List(times) { XpRow(d(startBack + it), stat, amount, source, "r$it") }
    private fun stat(key: String, xp: Double = 900.0, level: Int = 5, fading: Boolean = false, last: String? = d(0), eta: String? = null) =
        StatRow(key, xp, level, last, fading, eta)
    private fun snap(stats: List<StatRow>, xp: List<XpRow> = emptyList(), history: List<DayRow> = days(30)) =
        Snapshot(history.firstOrNull(), stats, history, 0L, xp = xp)

    @Test fun recoverySleepTipFirst() {
        val s = snap(listOf(stat("rec", 300.0, 3)), xp("rec", "sleep", 3, 15.0) + xp("rec", "hrv", 25, 10.0) + xp("rec", "calm_sleep", 1, 5.0))
        val tips = statDetail("rec", s)!!.tips
        assertEquals("Sleep target met on 3 of 30 nights. It's the biggest lever here: +15 a night.", tips.first())
        assertFalse(tips.any { it.startsWith("HRV in range") })
        assertTrue(tips.any { it.startsWith("Calm sleep (sleep stress under 20) on 1 nights") })
    }

    @Test fun recentRowsIncludeZeroSources() {
        val r = statDetail("str", snap(listOf(stat("str")), xp("str", "gym", 4, 40.0)))!!.recent
        assertEquals(SourceLine("Gym sessions", 4, "+160", muted = false), r[0])
        assertEquals(SourceLine("Personal records", 0, "+0", muted = true), r[1])
    }

    @Test fun decayRow() {
        val r = statDetail("ord", snap(listOf(stat("ord", 102.0, 2)), listOf(XpRow(d(1), "ord", -7.65, "decay", "x"))))!!
        assertEquals(SourceLine("Fading", 1, "−8", muted = false), r.recent.last())
        assertEquals("−8", r.total)
    }

    @Test fun totalSumsWindowOnly() {
        val s = snap(listOf(stat("str")), xp("str", "gym", 2, 40.0) + xp("str", "gym", 3, 40.0, startBack = 30))
        val det = statDetail("str", s)!!
        assertEquals("+80", det.total)
        assertEquals(2, det.recent[0].count)
    }

    @Test fun strTips() {
        val few = statDetail("str", snap(listOf(stat("str")), xp("str", "gym", 5, 40.0)))!!.tips
        assertEquals("5 gym sessions in the last 30 days. Each is +40; one more a week adds about +170 a month.", few[0])
        assertEquals("No personal records lately. Add a rep or a little weight to one main lift each session; every PR is +20.", few[1])
        val many = statDetail("str", snap(listOf(stat("str")), xp("str", "gym", 13, 40.0) + xp("str", "pr", 2, 20.0)))!!.tips
        assertEquals(listOf("2 personal records (+20 each). Keep nudging reps or weight up."), many)
    }

    @Test fun endTips() {
        val tips = statDetail("end", snap(listOf(stat("end")), xp("end", "ride", 7, 15.0) + xp("end", "z2", 6, 10.6)))!!.tips
        assertEquals(
            listOf(
                "7 rides and 64 zone-2 minutes. Each zone-2 minute is +1 on top of +15 per ride: an hour easy in zone 2 is worth up to +75.",
                "Re-test a benchmark ride: beating your last result is +40.",
            ),
            tips,
        )
    }

    @Test fun disMostMissed() {
        fun items(i: Int) = listOf(
            ChecklistItem("fuel:water", "fuel", "Water 3.5 L", done = i < 3, auto = false, tappable = true),
            ChecklistItem("fuel:supps", "fuel", "Supplements", done = i < 12, auto = false, tappable = true),
            ChecklistItem("fuel:m1", "fuel", "Breakfast", done = true, auto = false, tappable = true),
            ChecklistItem("task:x$i", "tasks", "Task", done = false, auto = false, tappable = true),
        )
        val s = snap(listOf(stat("dis", 140.0, 2)), xp("dis", "cycle", 7, 20.0), days(25, ::items))
        val tips = statDetail("dis", s)!!.tips
        assertEquals("The checklist reached 80% on 0 of 25 days (+10 each).", tips[0])
        // Tasks count against the server's 80% too: a day with any open task counts as a miss for "Open tasks".
        assertEquals("Most missed: Open tasks (25 of 25 days), Water 3.5 L (22 of 25 days).", tips[1])
        assertEquals("7 training-cycle sessions done (+20 each). Follow the plan's day as written to keep them coming.", tips[2])
    }

    @Test fun phyWeighInTip() {
        // 30 rows end Sat 5 Dec: whole ISO weeks inside the window are 9–15, 16–22 and 23–29 Nov; the current week
        // (30 Nov–6 Dec) counts because it already has a weigh-in. The partial week of 2–8 Nov is left out.
        val rows = listOf(XpRow(d(1), "phy", 25.0, "weigh_in", "w49"), XpRow(d(8), "phy", 25.0, "weigh_in", "w48"), XpRow(d(28), "phy", 25.0, "weigh_in", "w45"))
        val tips = statDetail("phy", snap(listOf(stat("phy")), rows))!!.tips
        assertEquals("Weighed in 2 of the last 4 weeks. One weigh-in a week is +25.", tips[0])
        assertEquals("No waist measurement lately: one a week is +10.", tips[1])
    }

    @Test fun currentWeekWithoutWeighInIsNotCountedYet() {
        val rows = listOf(XpRow(d(8), "phy", 25.0, "weigh_in", "w48"), XpRow(d(15), "phy", 25.0, "weigh_in", "w47"), XpRow(d(22), "phy", 25.0, "weigh_in", "w46"))
        val tips = statDetail("phy", snap(listOf(stat("phy")), rows))!!.tips
        assertFalse(tips.any { it.startsWith("Weighed in") }) // 3 of 3 whole weeks; this week is still open
    }

    @Test fun ordOpenTasks() {
        val todayRow = DayRow(
            d(0),
            checklist = listOf(
                ChecklistItem("task:a", "tasks", "A", done = false, auto = false, tappable = true),
                ChecklistItem("task:b", "tasks", "B", done = false, auto = false, tappable = true),
                ChecklistItem("task:c", "tasks", "C", done = true, auto = false, tappable = true),
            ),
        )
        val tips = statDetail("ord", snap(listOf(stat("ord", 102.0, 2)), xp("ord", "task", 11, 10.0), listOf(todayRow) + days(30).drop(1)))!!.tips
        assertEquals(listOf("2 open tasks on today's list, +10 each.", "11 tasks done in the last 30 days."), tips)
    }

    @Test fun fadingTipFirst() {
        val det = statDetail("end", snap(listOf(stat("end", fading = true, last = d(10))), emptyList()))!!
        assertEquals("This stat is fading. Earn any XP to stop the 1% daily loss: one ride (+15, plus its zone-2 minutes).", det.tips[0])
        assertEquals("Fading: no XP for 10 days. It loses 1% a day until you earn some.", det.fading)
    }

    @Test fun toNextText() {
        val det = statDetail("str", snap(listOf(stat("str", 900.0, 5, eta = "2026-12-10"))))!!
        assertEquals("100 XP to LVL 6 · next level ~10 Dec", det.toNext)
        assertEquals(0.6666667f, det.progress, 1e-4f)
        assertNull(det.fading)
    }

    @Test fun emptyLedger() {
        val det = statDetail("rec", snap(listOf(stat("rec", 300.0, 3)), emptyList()))!!
        assertTrue(det.recent.all { it.count == 0 && it.muted })
        assertEquals("+0", det.total)
        assertEquals(2, det.standing.size)
        assertEquals(3, det.earns.size - 1) // three rules plus the decay line
    }

    @Test fun shortHistory() {
        // Three days, all in the current week: no whole week has ended, so no weigh-in tip yet.
        val det = statDetail("phy", snap(listOf(stat("phy")), emptyList(), days(3)))!!
        assertEquals(listOf("No waist measurement lately: one a week is +10."), det.tips)
        val none = statDetail("rec", snap(listOf(stat("rec", 300.0, 3)), emptyList(), emptyList()))!!
        assertTrue(none.tips.isEmpty())
    }

    @Test fun unknownSourceShownRaw() {
        val r = statDetail("str", snap(listOf(stat("str")), xp("str", "mystery", 1, 5.0)))!!.recent
        assertEquals(SourceLine("mystery", 1, "+5", muted = false), r.last())
    }

    @Test fun noRowGivesNull() = assertNull(statDetail("str", snap(emptyList())))

    @Test fun atMostThreeTips() {
        val det = statDetail("rec", snap(listOf(stat("rec", 300.0, 3, fading = true)), emptyList()))!!
        assertEquals(3, det.tips.size)
        assertTrue(det.tips[0].startsWith("This stat is fading."))
    }

    @Test fun tracksAndEarnsCopy() {
        val det = statDetail("rec", snap(listOf(stat("rec", 300.0, 3))))!!
        assertEquals("Sleep, HRV and calm nights.", det.tracks)
        assertEquals("+15 per night at your sleep target", det.earns[0])
        assertEquals("Loses 1% a day after 7 days without XP", det.earns.last())
        assertEquals("Loses 1% a day after 14 days without XP", statDetail("phy", snap(listOf(stat("phy"))))!!.earns.last())
    }

    @Test fun ledgerNotLoadedMakesNoClaims() {
        val det = statDetail("str", snap(listOf(stat("str", fading = true)), emptyList()).copy(xp = null))!!
        assertNull(det.total)
        assertTrue(det.recent.isEmpty())
        assertEquals(listOf("This stat is fading. Earn any XP to stop the 1% daily loss: one gym session (+40)."), det.tips)
        assertEquals(2, det.standing.size)
    }

    @Test fun standingTipsAreActionable() {
        assertEquals("Sleep and protein drive strength: tick your meals so the Protein item fills itself.", statDetail("str", snap(listOf(stat("str"))))!!.standing[1])
        assertEquals(
            "Overdue tasks count against the 80% every day: finish or reschedule them.",
            statDetail("dis", snap(listOf(stat("dis"))))!!.standing[0],
        )
    }

    @Test fun badLastXpDateDoesNotCrash() {
        val det = statDetail("end", snap(listOf(stat("end", fading = true, last = "not-a-date"))))!!
        assertEquals("Fading: it loses 1% a day until you earn some.", det.fading)
    }

    @Test fun maxLevel() {
        val det = statDetail("str", snap(listOf(stat("str", 25.0 * 99 * 102 + 10, 100))))!!
        assertEquals("Max level", det.toNext)
        assertEquals(1f, det.progress)
    }

    @Test fun weeklyWeighInIsNotMostMissed() {
        // Weighing in every Saturday leaves the weekly item unticked Mon–Fri; that is not a missed habit.
        fun items(i: Int) = listOf(ChecklistItem("weigh:w", "weigh", "Weigh in", done = i % 7 == 0, auto = true, tappable = true))
        val tips = statDetail("dis", snap(listOf(stat("dis", 140.0, 2)), xp("dis", "cycle", 7, 20.0), days(25, ::items)))!!.tips
        assertFalse(tips.any { it.startsWith("Most missed") })
    }
}
