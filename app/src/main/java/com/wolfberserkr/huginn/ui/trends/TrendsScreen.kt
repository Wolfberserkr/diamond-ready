package com.wolfberserkr.huginn.ui.trends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.ui.TrendPoint
import com.wolfberserkr.huginn.core.ui.trendPoints
import com.wolfberserkr.huginn.ui.SnapshotViewModel
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.color

private const val DAYS = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendsScreen(vm: SnapshotViewModel = viewModel()) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val history = snap?.history
    val points = remember(history) { history?.let(::trendPoints)?.takeLast(DAYS).orEmpty() }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = vm::refresh,
        modifier = Modifier.fillMaxSize().background(Black),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (points.isEmpty()) {
                item {
                    Text(
                        if (refreshing) "Loading..." else "No data yet. Pull down to refresh.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Muted,
                    )
                }
            } else {
                item { ReadinessChart(points) }
                item { Sparkline("HRV", points.map { it.hrv }, "%.0f") }
                item { Sparkline("SLEEP (h)", points.map { it.sleepH }, "%.1f") }
                item { Sparkline("RESTING HR", points.map { it.rhr }, "%.0f") }
            }
        }
    }
}

/** Splits [values] into runs of consecutive non-null values; a null breaks the line (a gap). */
private fun DrawScope.drawSeries(values: List<Float?>, x: (Int) -> Float, y: (Float) -> Float, color: Color, width: Float) {
    var path = Path()
    var runStart = -1
    var runLen = 0
    values.forEachIndexed { i, v ->
        if (v != null) {
            if (runLen == 0) { path = Path(); path.moveTo(x(i), y(v)); runStart = i } else path.lineTo(x(i), y(v))
            runLen++
        }
        if (v == null || i == values.lastIndex) {
            // A lone point has no segment, so draw it as a dot.
            if (runLen == 1) drawCircle(color, width, Offset(x(runStart), y(values[runStart]!!)))
            else if (runLen > 1) drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
            runLen = 0
        }
    }
}

@Composable
private fun ReadinessChart(points: List<TrendPoint>) {
    val latest = points.lastOrNull { it.readiness != null }?.readiness
    val reveal by rememberEntrance()
    // Rings fade in over the last 30% of the line's draw-in.
    val ringAlpha = ((reveal - 0.7f) / 0.3f).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("READINESS, ${points.size} DAYS", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            latest?.let { Text(it.toString(), style = MaterialTheme.typography.headlineMedium, color = Amber) }
        }
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            val w = size.width
            val h = size.height
            val pad = 6.dp.toPx()
            val n = points.size
            fun x(i: Int) = if (n <= 1) w / 2 else pad + (w - 2 * pad) * i / (n - 1)
            fun y(score: Float) = pad + (h - 2 * pad) * (1f - score.coerceIn(0f, 100f) / 100f)
            // Zone backdrop: low < 50, moderate 50-74, ready >= 75.
            val bounds = listOf(100f to Band.READY, Band.READY_MIN.toFloat() to Band.MODERATE, Band.MODERATE_MIN.toFloat() to Band.LOW)
            bounds.forEachIndexed { idx, (top, band) ->
                val bottom = if (idx + 1 < bounds.size) bounds[idx + 1].first else 0f
                drawRect(band.color().copy(alpha = 0.12f), Offset(0f, y(top)), androidx.compose.ui.geometry.Size(w, y(bottom) - y(top)))
            }
            // Forecast dots (what was predicted for each day), then the actual line on top.
            points.forEachIndexed { i, p ->
                p.forecastForThisDay?.let { drawCircle(OnDark.copy(alpha = 0.8f * ringAlpha), 3.dp.toPx(), Offset(x(i), y(it.toFloat())), style = Stroke(1.5.dp.toPx())) }
            }
            clipRect(right = w * reveal) { drawSeries(points.map { it.readiness?.toFloat() }, ::x, ::y, Amber, 2.5.dp.toPx()) }
        }
        Text("Line: actual. Rings: forecast made the day before.", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Sparkline(title: String, values: List<Double?>, fmt: String) {
    val latest = values.lastOrNull { it != null }
    val reveal by rememberEntrance()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            Text(latest?.let { fmt.format(it) } ?: "-", style = MaterialTheme.typography.headlineMedium)
        }
        Canvas(Modifier.fillMaxWidth().height(48.dp)) {
            val present = values.filterNotNull()
            if (present.isEmpty()) return@Canvas
            val lo = present.min()
            val hi = present.max()
            val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
            val pad = 4.dp.toPx()
            val n = values.size
            fun x(i: Int) = if (n <= 1) size.width / 2 else pad + (size.width - 2 * pad) * i / (n - 1)
            fun y(v: Float) = pad + (size.height - 2 * pad) * (1f - (v - lo.toFloat()) / span.toFloat())
            clipRect(right = size.width * reveal) { drawSeries(values.map { it?.toFloat() }, ::x, ::y, Amber, 2.dp.toPx()) }
        }
    }
}
