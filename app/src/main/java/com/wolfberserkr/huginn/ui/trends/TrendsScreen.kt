package com.wolfberserkr.huginn.ui.trends

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.insights.patternLines
import com.wolfberserkr.huginn.core.ui.NO_DRIVERS
import com.wolfberserkr.huginn.core.ui.TrendRange
import com.wolfberserkr.huginn.core.ui.driverCards
import com.wolfberserkr.huginn.core.ui.habitLine
import com.wolfberserkr.huginn.core.ui.habitText
import com.wolfberserkr.huginn.core.ui.hitRate
import com.wolfberserkr.huginn.core.ui.hitRateText
import com.wolfberserkr.huginn.core.ui.inRange
import com.wolfberserkr.huginn.core.ui.readout
import com.wolfberserkr.huginn.core.ui.trendPoints
import com.wolfberserkr.huginn.health.HealthPermissions
import com.wolfberserkr.huginn.ui.SnapshotViewModel
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val CardColor = Color(0xFF1A1A1A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendsScreen(vm: SnapshotViewModel = viewModel()) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val rangeStore = remember { TrendRangeStore(context) }
    val range by rangeStore.range.collectAsStateWithLifecycle(initialValue = TrendRange.D30)
    val scope = rememberCoroutineScope()

    val history = snap?.history.orEmpty()
    val all = remember(snap) { snap?.let { trendPoints(it.history, it.weighIns, it.bodyFat) }.orEmpty() }
    val points = remember(all, range) { all.inRange(range) }
    val drivers = remember(all) { driverCards(all) } // all fetched days, never the range
    val hit = remember(points) { hitRateText(hitRate(points)) }
    val habit = remember(history, range) { habitText(habitLine(history, range)) }
    val patterns = remember(snap) { snap?.let(::patternLines).orEmpty() }

    var scrubIndex by remember(points) { mutableStateOf<Int?>(null) }
    val scrub = Scrub(scrubIndex) { scrubIndex = it }

    // null: Health Connect unavailable (no button, the permission screen may not exist); true until checked: no flash.
    var bodyFatAllowed by remember { mutableStateOf<Boolean?>(true) }
    LaunchedEffect(Unit) { bodyFatAllowed = AppGraph.weightSync.bodyFatAllowed() }
    val permissionLauncher = rememberLauncherForActivityResult(HealthPermissions.requestContract()) { granted ->
        bodyFatAllowed = HealthPermissions.BODY_FAT in granted
        scope.launch {
            // Run the one-time history import (if history access was just granted) before refreshing, so the
            // imported weigh-ins show at once.
            try {
                AppGraph.weightSync.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // offline: the hourly worker retries
            }
            vm.refresh()
        }
    }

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
                return@LazyColumn
            }
            item(key = "range") { RangeSwitch(range) { r -> scope.launch { rangeStore.save(r) } } }
            item(key = "readout") {
                Text(
                    scrubIndex?.let { points.getOrNull(it) }?.let(::readout) ?: "${points.size} DAYS",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (scrubIndex == null) Muted else OnDark,
                    // A full readout wraps to two lines; reserve them so the charts do not jump under the finger.
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Keys carry the range so a range switch replays the draw-in.
            item(key = "readiness-$range") { ReadinessChart(points, range, scrub) }
            item(key = "hit") { Text(hit, style = MaterialTheme.typography.bodyLarge) }
            item(key = "drivers") { Drivers(drivers) }
            item(key = "hrv-$range") { Sparkline("HRV", "HRV", range, points.map { it.hrv }, "%.0f", scrub) }
            item(key = "sleep-$range") { Sparkline("SLEEP (h)", "Sleep in hours", range, points.map { it.sleepH }, "%.1f", scrub) }
            item(key = "rhr-$range") { Sparkline("RESTING HR", "Resting heart rate", range, points.map { it.rhr }, "%.0f", scrub) }
            item(key = "bb-$range") { Sparkline("BODY BATTERY", "Body Battery", range, points.map { it.bodyBattery }, "%.0f", scrub) }
            item(key = "weight-$range") {
                Sparkline("WEIGHT (kg)", "Weight in kilos", range, points.map { it.weightKg }, "%.1f", scrub, connected = true, empty = "No weigh-ins in this range")
            }
            item(key = "fat-$range") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sparkline("BODY FAT (%)", "Body fat percent", range, points.map { it.bodyFatPct }, "%.1f", scrub, connected = true, empty = "No body-fat readings in this range")
                    if (bodyFatAllowed == false) {
                        OutlinedButton(onClick = { scope.launch { permissionLauncher.launch(AppGraph.weightSync.permissionsToRequest()) } }) {
                            Text("Allow body fat")
                        }
                    }
                }
            }
            if (patterns.isNotEmpty()) item(key = "patterns") { Patterns(patterns) }
            item(key = "habit") { Text(habit, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
private fun RangeSwitch(selected: TrendRange, onSelect: (TrendRange) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TrendRange.entries.forEach { r ->
            TextButton(onClick = { onSelect(r) }, modifier = Modifier.semantics { role = Role.Tab; this.selected = r == selected }) {
                Text(r.label, style = MaterialTheme.typography.titleMedium, color = if (r == selected) Amber else Muted)
            }
        }
    }
}

/** Personal patterns from the owner's last 90 days: a sentence and its "From N and M days" detail. */
@Composable
private fun Patterns(lines: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("PATTERNS", style = MaterialTheme.typography.titleMedium, color = Muted)
        lines.forEach { (text, detail) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
    }
}

@Composable
private fun Drivers(cards: List<String>) {
    if (cards.isEmpty()) {
        Text(NO_DRIVERS, style = MaterialTheme.typography.bodyLarge, color = Muted)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardColor, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            )
        }
    }
}
