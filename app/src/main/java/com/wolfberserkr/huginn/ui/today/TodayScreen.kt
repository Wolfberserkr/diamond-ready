package com.wolfberserkr.huginn.ui.today

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import com.wolfberserkr.huginn.core.a11y.checkState
import com.wolfberserkr.huginn.core.a11y.forecastSpoken
import com.wolfberserkr.huginn.core.today.waitingLines
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.core.Band
import com.wolfberserkr.huginn.core.data.ChecklistItem
import com.wolfberserkr.huginn.core.data.DayMetrics
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.Forecast
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.today.proverbFor
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate
import java.time.ZoneId
import com.wolfberserkr.huginn.ui.motion.Motion
import com.wolfberserkr.huginn.ui.motion.animatedValue
import com.wolfberserkr.huginn.ui.motion.countText
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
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
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()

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
            // Stable keys: an error row appearing must not remount (and replay) the dial below it.
            state.error?.let { msg ->
                item(key = "error") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::clearError) { Text("Dismiss") }
                    }
                }
            }
            if (day == null) {
                item(key = "empty") {
                    Text(
                        if (refreshing) "Loading..." else "No data yet. Pull down to refresh.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Muted,
                    )
                }
            } else {
                todayContent(day, state.asOf, state.pending, vm::onTick, snapshot)
            }
        }
    }

    if (showWeigh) WeighInSheet(onDismiss = vm::dismissWeigh)
}

private fun androidx.compose.foundation.lazy.LazyListScope.todayContent(
    day: DayRow,
    asOf: String?,
    pending: Set<String>,
    onTick: (String) -> Unit,
    snapshot: Snapshot?,
) {
    item(key = "dial") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            day.readiness?.let { ReadinessDial(it) }
            // Before last night's sleep data syncs (or while offline): say so, with yesterday's forecast for today.
            waitingLines(snapshot).forEach {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = Muted, textAlign = TextAlign.Center)
            }
            asOf?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
            proverbFor(LocalDate.now(ZoneId.systemDefault()))?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp, start = 8.dp, end = 8.dp),
                )
            }
        }
    }
    day.readiness?.why?.takeIf { it.isNotEmpty() }?.let { why ->
        item(key = "why") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                why.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
    item(key = "illness") { IllnessCard(snapshot) }
    day.metrics?.let { m -> item(key = "metrics") { MetricsRow(m) } }
    item(key = "sleep") { SleepPlanCard(snapshot) }
    item(key = "ride") { RideCard(snapshot) }
    day.forecast?.let { f -> item(key = "forecast") { ForecastCard(f) } }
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
    val entrance by rememberEntrance()
    val shown = animatedValue(f.score.coerceIn(0, 100).toFloat()) * entrance
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Read once with the final score, never mid-count.
        Row(
            Modifier.clearAndSetSemantics { contentDescription = forecastSpoken(f) },
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Tomorrow", style = MaterialTheme.typography.titleMedium, color = Muted)
            Text(countText(shown), style = MaterialTheme.typography.headlineMedium, color = band.color())
            Text(band.wire, style = MaterialTheme.typography.labelMedium, color = band.color())
        }
        ZoneBar(shown / 100f)
        if (f.why.isNotBlank()) Text(f.why, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Three band zones (low / moderate / ready) with a marker at [fraction] (score / 100, animated by the caller). */
@Composable
private fun ZoneBar(fraction: Float) {
    val low = Band.MODERATE_MIN.toFloat()
    val mid = (Band.READY_MIN - Band.MODERATE_MIN).toFloat()
    val high = (100 - Band.READY_MIN).toFloat()
    val frac = fraction.coerceIn(0f, 1f)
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
    val haptic = LocalHapticFeedback.current
    // Pop only when an item flips to done, not when an already-done item first appears.
    val pop = remember { Animatable(1f) }
    var wasDone by remember { mutableStateOf(item.done) }
    LaunchedEffect(item.done) {
        // A failed tick flips done back mid-pop; never leave the box enlarged.
        if (!item.done) pop.snapTo(1f)
        if (item.done && !wasDone) {
            pop.animateTo(1.15f, tween(Motion.POP_MS / 2))
            pop.animateTo(1f, tween(Motion.POP_MS / 2))
        }
        wasDone = item.done
    }
    val boxColor by animateColorAsState(if (item.done) Amber else Color(0xFF2A2A2A), tween(Motion.POP_MS), label = "box")
    val tickAlpha by animateFloatAsState(if (item.done) 1f else 0f, tween(Motion.POP_MS), label = "tick")
    val labelColor by animateColorAsState(if (item.done) Muted else OnDark, tween(Motion.POP_MS), label = "label")
    val action = if (weigh) "Enter weight" else if (item.done) "Mark not done" else "Mark done"
    val tick = {
        // The tick goes out at once; haptics and animation are cosmetic.
        haptic.performHapticFeedback(if (item.done) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        onTick(item.id)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            // One spoken row: the label, its state and what a tap does (the tick mark and pop are visual only).
            .clearAndSetSemantics {
                contentDescription = item.label + if (item.auto) ", automatic" else ""
                stateDescription = checkState(item.done, pending)
                role = if (weigh) Role.Button else Role.Checkbox
                if (clickable) onClick(label = action) { tick(); true }
            }
            .then(if (clickable) Modifier.clickable(onClickLabel = action) { tick() } else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(22.dp).scale(pop.value).clip(CircleShape).background(boxColor),
            contentAlignment = Alignment.Center,
        ) {
            if (tickAlpha > 0f) Text("✓", color = Black, style = MaterialTheme.typography.labelMedium.copy(color = Black), modifier = Modifier.alpha(tickAlpha))
        }
        Text(
            item.label,
            style = MaterialTheme.typography.bodyLarge,
            color = labelColor,
            modifier = Modifier.weight(1f),
        )
        if (item.auto) Text("auto", style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}
