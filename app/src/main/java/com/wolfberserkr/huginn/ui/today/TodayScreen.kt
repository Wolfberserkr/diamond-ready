package com.wolfberserkr.huginn.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayMetrics
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.color
import kotlin.math.roundToInt

private val GROUPS = listOf("training" to "Training", "fuel" to "Fuel", "weigh" to "Weigh-in", "tasks" to "Tasks")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(vm: TodayViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val showWeigh by vm.showWeigh.collectAsStateWithLifecycle()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = vm::refresh,
        modifier = Modifier.fillMaxSize().background(Black),
    ) {
        val day = state.day
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.error?.let { msg ->
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::clearError) { Text("Dismiss") }
                    }
                }
            }
            if (day == null) {
                item {
                    Text(
                        if (refreshing) "Loading..." else "No data yet. Pull down to refresh.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Muted,
                    )
                }
            } else {
                todayContent(day, state.asOf, state.pending, vm::onTick)
            }
        }
    }

    if (showWeigh) {
        AlertDialog(
            onDismissRequest = vm::dismissWeigh,
            confirmButton = { TextButton(onClick = vm::dismissWeigh) { Text("OK") } },
            title = { Text("Weigh-in") },
            text = { Text("Weigh-in entry coming soon") },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.todayContent(
    day: DayRow,
    asOf: String?,
    pending: Set<String>,
    onTick: (String) -> Unit,
) {
    item {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            day.readiness?.let { ReadinessDial(it) }
            asOf?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
        }
    }
    day.readiness?.why?.takeIf { it.isNotEmpty() }?.let { why ->
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                why.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
    day.metrics?.let { m -> item { MetricsRow(m) } }
    day.forecast?.let { f -> item { ForecastCard(f) } }
    GROUPS.forEach { (key, title) ->
        val items = day.checklist.filter { it.group == key }
        if (items.isNotEmpty()) {
            item(key = "h-$key") { Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(items, key = { it.id }) { ChecklistRow(it, it.id in pending, onTick) }
        }
    }
}

@Composable
private fun MetricsRow(m: DayMetrics) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Metric("HRV", m.hrv?.roundToInt()?.toString())
        Metric("RHR", m.rhr?.roundToInt()?.toString())
        Metric("SLEEP", m.sleepH?.let { "%.1f h".format(it) })
        Metric("BATTERY", m.bodyBattery?.roundToInt()?.toString())
    }
}

@Composable
private fun Metric(label: String, value: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value ?: "-", style = MaterialTheme.typography.headlineMedium)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ForecastCard(f: Forecast) {
    val band = Band.parse(f.band) ?: Band.forScore(f.score)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tomorrow", style = MaterialTheme.typography.titleMedium, color = Muted)
            Text(f.score.toString(), style = MaterialTheme.typography.headlineMedium, color = band.color())
            Text(band.wire, style = MaterialTheme.typography.labelMedium, color = band.color())
        }
        ZoneBar(f.score)
        if (f.why.isNotBlank()) Text(f.why, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Three band zones (low / moderate / ready) with a marker at [score]. */
@Composable
private fun ZoneBar(score: Int) {
    val low = Band.MODERATE_MIN.toFloat()
    val mid = (Band.READY_MIN - Band.MODERATE_MIN).toFloat()
    val high = (100 - Band.READY_MIN).toFloat()
    val frac = score.coerceIn(0, 100) / 100f
    Box(Modifier.fillMaxWidth().height(10.dp)) {
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(5.dp))) {
            Box(Modifier.weight(low).fillMaxSize().background(Band.LOW.color().copy(alpha = 0.6f)))
            Box(Modifier.weight(mid).fillMaxSize().background(Band.MODERATE.color().copy(alpha = 0.6f)))
            Box(Modifier.weight(high).fillMaxSize().background(Band.READY.color().copy(alpha = 0.6f)))
        }
        Row(Modifier.fillMaxSize()) {
            if (frac > 0f) Box(Modifier.weight(frac))
            Box(Modifier.width(3.dp).fillMaxSize().background(Color.White))
            if (frac < 1f) Box(Modifier.weight(1f - frac))
        }
    }
}

@Composable
private fun ChecklistRow(item: ChecklistItem, pending: Boolean, onTick: (String) -> Unit) {
    val weigh = item.group == "weigh"
    val clickable = (item.tappable || weigh) && !pending
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (clickable) Modifier.clickable { onTick(item.id) } else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (item.done) Amber else Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center,
        ) { if (item.done) Text("✓", color = Black, style = MaterialTheme.typography.labelMedium.copy(color = Black)) }
        Text(
            item.label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (item.done) Muted else OnDark,
            modifier = Modifier.weight(1f),
        )
        if (item.auto) Text("auto", style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}
