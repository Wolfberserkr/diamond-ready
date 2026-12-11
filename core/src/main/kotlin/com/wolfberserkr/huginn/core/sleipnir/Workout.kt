package com.wolfberserkr.huginn.core.sleipnir

import com.wolfberserkr.huginn.core.data.PlanStep
import kotlin.math.roundToInt

// A planned workout's steps (repeat groups already expanded by the server) as the screens show them:
// a zone strip, a step list with each repeat group collapsed into one row, and the live ride's cursor.

/** One step of the zone strip: [minutes] long, in Viking zone [zone]. */
data class ZoneBlock(val minutes: Double, val zone: Int)

/** One row of the step list. */
data class StepRow(val name: String, val duration: String, val target: String, val zone: Int)

/**
 * Where a ride [elapsedS] seconds in stands: step [index] of [total], [secLeft] in it, [progress] (0–1) through it,
 * and the [next] step's name and duration (null on the last step). [done] once the workout is over.
 */
data class StepCursor(
    val index: Int, val total: Int, val name: String, val zone: Int, val secLeft: Int,
    val progress: Float, val next: String?, val done: Boolean,
)

fun zoneBlocks(steps: List<PlanStep>): List<ZoneBlock> = steps.map { ZoneBlock(it.sec / 60.0, it.zone) }

/** "Z4 · 151–167 bpm", or "Z2" when the step has no heart-rate band. */
fun targetText(s: PlanStep): String =
    if (s.lo != null && s.hi != null) "Z${s.zone} · ${s.lo}–${s.hi} bpm" else "Z${s.zone}"

/** 900 → "15′", 210 → "3′30″", 30 → "30″", 5400 → "1h 30′". */
fun durationText(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    val sec = if (r > 0) "$r″" else ""
    return when {
        h > 0 -> "${h}h" + (if (m > 0) " $m′" else "") + (if (r > 0) " $sec" else "")
        m > 0 -> "$m′$sec"
        else -> "$r″"
    }
}

/** The step list, with each repeat group collapsed: "Climb ×4", "4 × 3′ / 3′30″", the interval's target. */
fun stepRows(steps: List<PlanStep>): List<StepRow> {
    val rows = mutableListOf<StepRow>()
    var i = 0
    while (i < steps.size) {
        val s = steps[i]
        val reps = s.reps ?: 0
        val group = if (reps > 0 && s.rep == 1) repeatGroup(steps, i, reps) else null
        if (group == null) {
            rows += StepRow(s.name, durationText(s.sec), targetText(s), s.zone)
            i++
            continue
        }
        val perRep = group.subList(0, group.size / reps)
        val lead = perRep.firstOrNull { it.kind == "interval" } ?: perRep.first()
        rows += StepRow(
            "${lead.name} ×$reps",
            "$reps × " + perRep.joinToString(" / ") { durationText(it.sec) },
            targetText(lead),
            lead.zone,
        )
        i += group.size
    }
    return rows
}

/**
 * The group starting at [start]: the steps of rep 1 (the run of rep == 1), repeated [reps] times with rep 1..[reps].
 * Null when the steps that follow don't form a whole group.
 */
private fun repeatGroup(steps: List<PlanStep>, start: Int, reps: Int): List<PlanStep>? {
    var k = 0
    while (start + k < steps.size && steps[start + k].rep == 1 && steps[start + k].reps == reps) k++
    val end = start + k * reps
    if (k == 0 || end > steps.size) return null
    for (j in start until end) {
        val expected = (j - start) / k + 1
        if (steps[j].reps != reps || steps[j].rep != expected) return null
    }
    return steps.subList(start, end)
}

/** Where a ride [elapsedS] seconds into the workout stands; null when there are no steps. */
fun stepCursor(steps: List<PlanStep>, elapsedS: Int): StepCursor? {
    if (steps.isEmpty()) return null
    val t = elapsedS.coerceAtLeast(0)
    var from = 0
    for ((i, s) in steps.withIndex()) {
        val to = from + s.sec
        if (t < to) {
            val next = steps.getOrNull(i + 1)?.let { "${it.name} ${durationText(it.sec)}" }
            return StepCursor(
                index = i, total = steps.size, name = displayName(s), zone = s.zone, secLeft = to - t,
                progress = if (s.sec > 0) (t - from).toFloat() / s.sec else 1f, next = next, done = false,
            )
        }
        from = to
    }
    val last = steps.last()
    return StepCursor(steps.size - 1, steps.size, displayName(last), last.zone, 0, 1f, null, true)
}

private fun displayName(s: PlanStep): String =
    if (s.rep != null && s.reps != null) "${s.name} ${s.rep} of ${s.reps}" else s.name

fun totalMinutes(steps: List<PlanStep>): Int = (steps.sumOf { it.sec } / 60.0).roundToInt()

fun minutesInZone(steps: List<PlanStep>, zone: Int): Int =
    (steps.filter { it.zone == zone }.sumOf { it.sec } / 60.0).roundToInt()
