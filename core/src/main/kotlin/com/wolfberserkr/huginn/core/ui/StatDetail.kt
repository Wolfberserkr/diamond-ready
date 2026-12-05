package com.wolfberserkr.huginn.core.ui

import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.XpRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** One "last 30 days" row: an XP source, how often it paid out, and its XP total. [muted]: it earned nothing. */
data class SourceLine(val label: String, val count: Int, val xp: String, val muted: Boolean)

/** Everything the stat detail sheet shows, as ready text. */
data class StatDetail(
    val key: String,
    val name: String,
    val level: Int,
    val progress: Float,
    val toNext: String,
    val fading: String?,
    val tracks: String,
    val earns: List<String>,
    val recent: List<SourceLine>,
    /** Null when the ledger is not loaded: then [recent] is empty and no personal tips are given. */
    val total: String?,
    val tips: List<String>,
    val standing: List<String>,
)

/** Days of XP ledger and history the sheet looks at, ending at today's row. */
const val DETAIL_WINDOW_DAYS = 30

private const val MAX_TIPS = 3

/** The server's level cap (`HUGINN.levels.max`). */
private const val MAX_LEVEL = 100
private const val DECAY = "decay"

private class Source(val id: String, val label: String)

/** Per-stat copy and the server's XP rules (mirrors SoloLeveling `HUGINN.xp` and `HUGINN.decay`). */
private class Guide(
    val tracks: String,
    val sources: List<Source>,
    val earns: List<String>,
    val idleDays: Int,
    val quickest: String,
    val standing: List<String>,
)

private val GUIDES: Map<String, Guide> = mapOf(
    "str" to Guide(
        "Gym sessions and personal records.",
        listOf(Source("gym", "Gym sessions"), Source("pr", "Personal records")),
        listOf("+40 per gym session", "+20 per personal record"),
        7, "one gym session (+40)",
        listOf("Log every set in THE SYSTEM: PRs are found from logged sets.", "Sleep and protein drive strength: tick your meals so the Protein item fills itself."),
    ),
    "end" to Guide(
        "Rides, zone-2 minutes and benchmark tests.",
        listOf(Source("ride", "Rides"), Source("z2", "Zone-2 rides"), Source("bench", "Benchmarks beaten")),
        listOf("+15 per ride", "+1 per zone-2 minute (HR 115–135)", "+40 for beating a benchmark"),
        7, "one ride (+15, plus its zone-2 minutes)",
        listOf("Keep easy rides truly easy: zone 2 only counts at HR 115–135.", "Rides sync from Garmin; no logging needed."),
    ),
    "rec" to Guide(
        "Sleep, HRV and calm nights.",
        listOf(Source("sleep", "Sleep target met"), Source("hrv", "HRV in range"), Source("calm_sleep", "Calm sleep")),
        listOf("+15 per night at your sleep target", "+10 per day with HRV in range", "+5 per night with sleep stress under 20"),
        7, "one night at your sleep target (+15)",
        listOf("On night shifts, protect one long sleep block plus a short pre-shift nap.", "Keep wake time steady on days off too."),
    ),
    "dis" to Guide(
        "The training cycle, the daily checklist and deload weeks.",
        listOf(Source("cycle", "Cycle sessions done"), Source("checklist", "Checklist 80% days"), Source("deload", "Deload weeks kept")),
        listOf("+20 per training-cycle session done", "+10 per day with 80% of the checklist done", "+15 per deload week with no hard rides"),
        7, "one day with 80% of the checklist (+10)",
        listOf("Overdue tasks count against the 80% every day: finish or reschedule them.", "Deload weeks count: no hard rides that week is +15."),
    ),
    "phy" to Guide(
        "Weekly weigh-ins, waist and progress toward your checkpoint weight.",
        listOf(
            Source("weigh_in", "Weekly weigh-ins"),
            Source("toward", "Weeks closer to checkpoint"),
            Source("waist", "Waist logged"),
            Source("checkpoint", "Checkpoints hit"),
        ),
        listOf(
            "+25 for a weigh-in each week",
            "+20 for a week closer to your checkpoint weight",
            "+10 for a waist measurement each week",
            "+100 for hitting a checkpoint",
        ),
        14, "one weigh-in (+25)",
        listOf("Weigh at the same time and in the same conditions; the trend matters, not single readings.", "Log waist weekly in THE SYSTEM."),
    ),
    "ord" to Guide(
        "Tasks done.",
        listOf(Source("task", "Tasks done")),
        listOf("+10 per task done"),
        7, "one task done (+10)",
        listOf("Break big tasks into ones you can finish in a day.", "Clear overdue tasks first; they stay on the list."),
    ),
)

private val ETA_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** Rounded XP with its sign; negative uses the true minus. */
private fun signed(v: Double): String {
    val r = v.roundToInt()
    return if (r < 0) "−${-r}" else "+$r"
}

/** Window facts the tip rules read. */
private class Window(snapshot: Snapshot, stat: String) {
    val today: LocalDate? = (snapshot.today ?: snapshot.history.firstOrNull())?.localDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private val from: String? = today?.minusDays((DETAIL_WINDOW_DAYS - 1).toLong())?.toString()
    private fun inWindow(date: String) = from != null && date >= from && date <= today.toString()

    val loaded: Boolean = snapshot.xp != null
    val rows: List<XpRow> = snapshot.xp.orEmpty().filter { it.stat == stat && inWindow(it.localDate) }
    val history = snapshot.history.filter { inWindow(it.localDate) }
    val days: Int = history.size
    val weeks: Int = maxOf(1, (days / 7.0).roundToInt())

    private fun week(date: LocalDate) = date.with(DayOfWeek.MONDAY)
    private val currentWeek = today?.let(::week)
    private fun weighedIn(wk: LocalDate) = rows.any {
        it.source == "weigh_in" && it.amount > 0 && runCatching { week(LocalDate.parse(it.localDate)) }.getOrNull() == wk
    }

    /**
     * ISO weeks the weigh-in tip judges, the way the server grants weigh-ins (one per ISO week): weeks with history
     * that lie wholly inside the window, plus the current week once it has a weigh-in (it is not over yet).
     */
    val weighWeeks: List<LocalDate> = history
        .mapNotNull { runCatching { week(LocalDate.parse(it.localDate)) }.getOrNull() }
        .distinct()
        .filter { wk -> from != null && wk.toString() >= from && (wk != currentWeek || weighedIn(wk)) }
    val weighIns: Int = weighWeeks.count(::weighedIn)

    /** Times a source paid out (positive XP). */
    fun count(source: String) = rows.count { it.source == source && it.amount > 0 }
    fun sum(source: String) = rows.filter { it.source == source }.sumOf { it.amount }
}

/** Builds the sheet for stat [key]; null when the stat has no row or is unknown. [k] is the level-curve constant. */
fun statDetail(key: String, snapshot: Snapshot, k: Int = 25): StatDetail? {
    val guide = GUIDES[key] ?: return null
    val row = snapshot.stats.firstOrNull { it.stat == key } ?: return null
    val name = statName(key) ?: return null
    val w = Window(snapshot, key)

    val l = row.level.coerceAtLeast(1)
    val start = k.toDouble() * (l - 1) * (l + 2)
    val end = k.toDouble() * l * (l + 3)
    val progress = ((row.xp - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()
    val eta = row.nextLevelEta?.let { runCatching { " · next level ~" + LocalDate.parse(it).format(ETA_FORMAT) }.getOrNull() }.orEmpty()
    val atMax = l >= MAX_LEVEL
    val toNext = if (atMax) "Max level" else "${maxOf(0, (end - row.xp).roundToInt())} XP to LVL ${l + 1}$eta"

    val idle = row.lastXpDate?.let { last ->
        w.today?.let { today -> runCatching { ChronoUnit.DAYS.between(LocalDate.parse(last), today) }.getOrNull() }
    }
    val fading = if (!row.fading) null else if (idle != null) {
        "Fading: no XP for $idle days. It loses 1% a day until you earn some."
    } else {
        "Fading: it loses 1% a day until you earn some."
    }

    val known = guide.sources.map { it.id }.toSet()
    val recent = if (!w.loaded) emptyList() else buildList {
        guide.sources.forEach { src ->
            val n = w.count(src.id)
            add(SourceLine(src.label, n, signed(w.sum(src.id)), muted = n == 0))
        }
        w.rows.map { it.source }.distinct().filter { it !in known && it != DECAY }.forEach { src ->
            add(SourceLine(src, w.count(src), signed(w.sum(src)), muted = w.count(src) == 0))
        }
        val decay = w.sum(DECAY)
        if (decay.roundToInt() != 0) add(SourceLine("Fading", w.rows.count { it.source == DECAY && it.amount < 0 }, signed(decay), muted = false))
    }

    val tips = buildList {
        if (row.fading) add("This stat is fading. Earn any XP to stop the 1% daily loss: ${guide.quickest}.")
        if (w.loaded && w.days > 0) addAll(personalTips(key, w, snapshot))
    }.take(MAX_TIPS)

    return StatDetail(
        key = key,
        name = name,
        level = row.level,
        progress = if (atMax) 1f else progress,
        toNext = toNext,
        fading = fading,
        tracks = guide.tracks,
        earns = guide.earns + "Loses 1% a day after ${guide.idleDays} days without XP",
        recent = recent,
        total = if (w.loaded) signed(w.rows.sumOf { it.amount }) else null,
        tips = tips,
        standing = guide.standing,
    )
}

private fun personalTips(key: String, w: Window, snapshot: Snapshot): List<String> = buildList {
    val d = w.days
    when (key) {
        "str" -> {
            val gym = w.count("gym")
            val pr = w.count("pr")
            if (gym < 3 * w.weeks) add("$gym gym sessions in the last $d days. Each is +40; one more a week adds about +170 a month.")
            if (pr == 0) add("No personal records lately. Add a rep or a little weight to one main lift each session; every PR is +20.")
            else add("$pr personal records (+20 each). Keep nudging reps or weight up.")
        }
        "end" -> {
            add(
                "${w.count("ride")} rides and ${w.sum("z2").roundToInt()} zone-2 minutes. " +
                    "Each zone-2 minute is +1 on top of +15 per ride: an hour easy in zone 2 is worth up to +75.",
            )
            if (w.count("bench") == 0) add("Re-test a benchmark ride: beating your last result is +40.")
        }
        "rec" -> {
            val sleep = w.count("sleep")
            val hrv = w.count("hrv")
            val calm = w.count("calm_sleep")
            if (sleep < d / 2.0) add("Sleep target met on $sleep of $d nights. It's the biggest lever here: +15 a night.")
            if (hrv < d / 2.0) add("HRV in range on $hrv of $d days (+10 each). Easy days, alcohol-free evenings and a steady bedtime help most.")
            if (calm < d / 4.0) {
                add("Calm sleep (sleep stress under 20) on $calm nights (+5 each). A cool, dark room and no screens or food in the last hour lower it.")
            }
        }
        "dis" -> {
            val days80 = w.count("checklist")
            if (days80 < d / 2.0) add("The checklist reached 80% on $days80 of $d days (+10 each).")
            mostMissed(w)?.let { add(it) }
            val cycle = w.count("cycle")
            if (cycle > 0) add("$cycle training-cycle sessions done (+20 each). Follow the plan's day as written to keep them coming.")
            else add("No training-cycle sessions done lately (+20 each). Follow the plan's day as written to start the count.")
        }
        "phy" -> {
            val weeks = w.weighWeeks.size
            if (weeks > 0 && w.weighIns < weeks) add("Weighed in ${w.weighIns} of the last $weeks weeks. One weigh-in a week is +25.")
            if (w.count("waist") == 0) add("No waist measurement lately: one a week is +10.")
        }
        "ord" -> {
            val open = snapshot.today?.checklist?.count { it.group == "tasks" && !it.done } ?: 0
            if (open > 0) add("$open open tasks on today's list, +10 each.")
            add("${w.count("task")} tasks done in the last $d days.")
        }
    }
}

private const val MIN_PRESENT = 5
private const val MISS_RATE = 0.5

/**
 * "Most missed: Water 3.5 L (22 of 25 days), …" over the window's checklists. Tasks are pooled as "Open tasks": a
 * day with any open task is a miss. Training and steps items, whose labels change daily, are pooled by kind. The
 * weekly weigh-in is left out: it stays unticked until that week's weigh-in day even for someone who weighs in every
 * week, and the Physique sheet covers it.
 */
private fun mostMissed(w: Window): String? {
    data class Tally(var label: String, var present: Int = 0, var missed: Int = 0)
    val tallies = LinkedHashMap<String, Tally>()
    // History is newest first, so the first label seen for an item is its current one.
    w.history.forEach { day ->
        val tasks = day.checklist.filter { it.group == "tasks" }
        if (tasks.isNotEmpty()) {
            val t = tallies.getOrPut("tasks") { Tally("Open tasks") }
            t.present++
            if (tasks.any { !it.done }) t.missed++
        }
        day.checklist.filter { it.group != "tasks" && it.group != "weigh" }.forEach { item ->
            val kind = item.id.substringBefore(':')
            val key = if (kind == "train" || kind == "steps") kind else item.id
            val label = when (kind) { "train" -> "Training"; "steps" -> "Steps"; else -> item.label }
            val t = tallies.getOrPut(key) { Tally(label) }
            t.present++
            if (!item.done) t.missed++
        }
    }
    val top = tallies.values
        .filter { it.present >= MIN_PRESENT && it.missed >= MISS_RATE * it.present }
        .sortedByDescending { it.missed }
        .take(2)
    if (top.isEmpty()) return null
    return "Most missed: " + top.joinToString(", ") { "${it.label} (${it.missed} of ${it.present} days)" } + "."
}
