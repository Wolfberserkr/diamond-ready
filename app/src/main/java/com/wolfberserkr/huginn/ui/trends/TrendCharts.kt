package com.wolfberserkr.huginn.ui.trends

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.wolfberserkr.huginn.core.a11y.readinessChartSpoken
import com.wolfberserkr.huginn.core.a11y.seriesSpoken
import com.wolfberserkr.huginn.core.ui.TrendRange
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.ui.TrendPoint
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.color
import kotlin.math.roundToInt

/** Shared touch-and-drag state: the scrubbed day index into the shown points, or null at rest. */
class Scrub(val index: Int?, val onChange: (Int?) -> Unit)

/** x of day [i] of [n] across [width] with [pad] on each side. */
private fun dayX(i: Int, n: Int, width: Float, pad: Float) = if (n <= 1) width / 2 else pad + (width - 2 * pad) * i / (n - 1)

/** Nearest day index to [x]; the inverse of [dayX]. */
private fun dayAt(x: Float, n: Int, width: Float, pad: Float): Int =
    if (n <= 1) 0 else (((x - pad) / (width - 2 * pad)) * (n - 1)).roundToInt().coerceIn(0, n - 1)

/**
 * Long-press then drag to scrub: a plain vertical swipe still scrolls the list, and once the press is held the
 * drag is consumed so the page does not scroll under the finger.
 */
@Composable
private fun scrubModifier(n: Int, pad: Dp, scrub: Scrub): Modifier {
    val haptics = LocalHapticFeedback.current
    val onChange by rememberUpdatedState(scrub.onChange)
    return Modifier.pointerInput(n) {
        val p = pad.toPx()
        fun at(x: Float) = dayAt(x, n, size.width.toFloat(), p)
        detectDragGesturesAfterLongPress(
            onDragStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onChange(at(it.x)) },
            onDrag = { change, _ -> change.consume(); onChange(at(change.position.x)) },
            onDragEnd = { onChange(null) },
            onDragCancel = { onChange(null) },
        )
    }
}

private fun DrawScope.drawHairline(index: Int?, n: Int, pad: Float) {
    if (index == null || n == 0) return
    val x = dayX(index, n, size.width, pad)
    drawLine(OnDark.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
}

/** Splits [values] into runs of consecutive non-null values; a null breaks the line (a gap). A lone point is a dot. */
private fun DrawScope.drawSeries(values: List<Float?>, x: (Int) -> Float, y: (Float) -> Float, brush: Brush, width: Float) {
    var path = Path()
    var runStart = -1
    var runLen = 0
    values.forEachIndexed { i, v ->
        if (v != null) {
            if (runLen == 0) { path = Path(); path.moveTo(x(i), y(v)); runStart = i } else path.lineTo(x(i), y(v))
            runLen++
        }
        if (v == null || i == values.lastIndex) {
            if (runLen == 1) drawCircle(brush, width, Offset(x(runStart), y(values[runStart]!!)))
            else if (runLen > 1) drawPath(path, brush, style = Stroke(width = width, cap = StrokeCap.Round))
            runLen = 0
        }
    }
}

/** Joins every non-null point, across gaps (weigh-ins are not daily). A single point is a dot. */
private fun DrawScope.drawConnected(values: List<Float?>, x: (Int) -> Float, y: (Float) -> Float, color: Color, width: Float) {
    val pts = values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i), y(it)) } }
    if (pts.isEmpty()) return
    pts.forEach { drawCircle(color, width * 1.1f, it) }
    if (pts.size < 2) return
    val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
    drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
}

private val READINESS_PAD = 6.dp
private val SPARK_PAD = 4.dp

@Composable
fun ReadinessChart(points: List<TrendPoint>, range: TrendRange, scrub: Scrub) {
    val showRings = range.showRings
    val latest = points.lastOrNull { it.readiness != null }?.readiness
    val reveal by rememberEntrance()
    // Rings fade in over the last 30% of the line's draw-in.
    val ringAlpha = ((reveal - 0.7f) / 0.3f).coerceIn(0f, 1f)
    val n = points.size
    // The chart is drawn and scrubbed by long-press and drag; TalkBack gets one summary of the range instead.
    val spoken = readinessChartSpoken(range, points.map { it.readiness })
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("READINESS", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            latest?.let { Text(it.toString(), style = MaterialTheme.typography.headlineMedium, color = Band.forScore(it).color()) }
        }
        Canvas(Modifier.fillMaxWidth().height(160.dp).then(scrubModifier(n, READINESS_PAD, scrub))) {
            val w = size.width
            val h = size.height
            val pad = READINESS_PAD.toPx()
            fun x(i: Int) = dayX(i, n, w, pad)
            fun y(score: Float) = pad + (h - 2 * pad) * (1f - score.coerceIn(0f, 100f) / 100f)
            // Zone backdrop: low < 50, moderate 50-74, ready >= 75.
            val bounds = listOf(100f to Band.READY, Band.READY_MIN.toFloat() to Band.MODERATE, Band.MODERATE_MIN.toFloat() to Band.LOW)
            bounds.forEachIndexed { idx, (top, band) ->
                val bottom = if (idx + 1 < bounds.size) bounds[idx + 1].first else 0f
                drawRect(band.color().copy(alpha = 0.12f), Offset(0f, y(top)), Size(w, y(bottom) - y(top)))
            }
            if (showRings) {
                points.forEachIndexed { i, p ->
                    p.forecastForThisDay?.let { drawCircle(OnDark.copy(alpha = 0.8f * ringAlpha), 3.dp.toPx(), Offset(x(i), y(it.toFloat())), style = Stroke(1.5.dp.toPx())) }
                }
            }
            // The line takes its zone's colour: hard stops at the y of 75 and 50.
            val f75 = y(Band.READY_MIN.toFloat()) / h
            val f50 = y(Band.MODERATE_MIN.toFloat()) / h
            val ready = Band.READY.color()
            val moderate = Band.MODERATE.color()
            val low = Band.LOW.color()
            val zones = Brush.verticalGradient(
                0f to ready, f75 to ready, f75 to moderate, f50 to moderate, f50 to low, 1f to low,
                startY = 0f, endY = h,
            )
            clipRect(right = w * reveal) { drawSeries(points.map { it.readiness?.toFloat() }, ::x, ::y, zones, 2.5.dp.toPx()) }
            drawHairline(scrub.index, n, pad)
        }
        Text(
            if (showRings) "Line: actual, coloured by zone. Rings: forecast made the day before." else "Line: actual, coloured by zone.",
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/**
 * A small chart. [connected] joins all readings across gaps (weight, body fat); otherwise gaps break the line.
 * [empty] replaces the chart when nothing is in range (null keeps an empty chart, as for daily metrics).
 */
@Composable
fun Sparkline(
    title: String,
    spokenTitle: String,
    range: TrendRange,
    values: List<Double?>,
    fmt: String,
    scrub: Scrub,
    connected: Boolean = false,
    empty: String? = null,
) {
    val latest = values.lastOrNull { it != null }
    val reveal by rememberEntrance()
    val n = values.size
    val spoken = seriesSpoken(spokenTitle, range, values, fmt, empty.orEmpty())
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            Text(latest?.let { fmt.format(it) } ?: "-", style = MaterialTheme.typography.headlineMedium)
        }
        if (latest == null && empty != null) {
            Text(empty, style = MaterialTheme.typography.bodyLarge, color = Muted)
            return@Column
        }
        Canvas(Modifier.fillMaxWidth().height(48.dp).then(scrubModifier(n, SPARK_PAD, scrub))) {
            val pad = SPARK_PAD.toPx()
            drawHairline(scrub.index, n, pad)
            val present = values.filterNotNull()
            if (present.isEmpty()) return@Canvas
            val lo = present.min()
            val hi = present.max()
            val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
            fun x(i: Int) = dayX(i, n, size.width, pad)
            fun y(v: Float) = if (hi - lo <= 1e-9) size.height / 2 else pad + (size.height - 2 * pad) * (1f - (v - lo.toFloat()) / span.toFloat())
            val series = values.map { it?.toFloat() }
            clipRect(right = size.width * reveal) {
                if (connected) drawConnected(series, ::x, ::y, Amber, 2.dp.toPx())
                else drawSeries(series, ::x, ::y, SolidColor(Amber), 2.dp.toPx())
            }
        }
    }
}
