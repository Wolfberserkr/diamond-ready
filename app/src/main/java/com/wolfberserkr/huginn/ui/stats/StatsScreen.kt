package com.wolfberserkr.huginn.ui.stats

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import com.wolfberserkr.huginn.core.a11y.hexagonSpoken
import com.wolfberserkr.huginn.core.a11y.overallSpoken
import com.wolfberserkr.huginn.core.a11y.statSpoken
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.core.ui.StatCard
import com.wolfberserkr.huginn.core.ui.hexagon
import com.wolfberserkr.huginn.core.ui.overall
import com.wolfberserkr.huginn.core.ui.statCards
import com.wolfberserkr.huginn.core.ui.statDetail
import com.wolfberserkr.huginn.ui.SnapshotViewModel
import com.wolfberserkr.huginn.ui.motion.Motion
import com.wolfberserkr.huginn.ui.motion.animatedValue
import com.wolfberserkr.huginn.ui.motion.countText
import com.wolfberserkr.huginn.ui.motion.rememberEntrance
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.Red
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ETA_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** "2026-12-13" -> "next level ~13 Dec"; null when absent or unparseable. */
private fun etaText(eta: String?): String? =
    eta?.let { runCatching { "next level ~" + LocalDate.parse(it).format(ETA_FORMAT) }.getOrNull() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: SnapshotViewModel = viewModel()) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val stats = snap?.stats
    val cards = remember(stats) { stats?.let(::statCards).orEmpty() }
    val total = remember(stats) { stats?.let { overall(it) } }
    val hex = remember(cards) { hexagon(cards) }
    // Saveable, so the open sheet survives rotation.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = remember(open, snap) { open?.let { key -> snap?.let { statDetail(key, it) } } }
    // Once a snapshot is loaded, a stat whose row has disappeared closes the sheet for good rather than leaving it to
    // reopen by itself later. While no snapshot is loaded yet (just after recreation), the choice is kept.
    LaunchedEffect(open, detail, snap) { if (open != null && detail == null && snap != null) open = null }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = vm::refresh,
        modifier = Modifier.fillMaxSize().background(Black),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (total == null && cards.isEmpty()) {
                item {
                    Text(
                        if (refreshing) "Loading..." else "No data yet. Pull down to refresh.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Muted,
                    )
                }
            }
            hex?.let { item(key = "hex") { StatHexagon(it, description = hexagonSpoken(cards)) { i -> cards.getOrNull(i)?.let { c -> open = c.key } } } }
            total?.let { item(key = "overall") { OverallCard(it) } }
            // Bars fill top to bottom, overall first.
            val first = if (total != null) 1 else 0
            itemsIndexed(cards, key = { _, c -> c.key }) { i, c ->
                StatCardView(
                    c,
                    (first + i) * Motion.BAR_STAGGER_MS,
                    // One spoken sentence with final values (the bars and numbers animate), and the Details action.
                    Modifier
                        .clearAndSetSemantics {
                            contentDescription = statSpoken(c)
                            role = Role.Button
                            onClick(label = "Details") { open = c.key; true }
                        }
                        .clickable(onClickLabel = "Details") { open = c.key },
                )
            }
            if (cards.isNotEmpty()) {
                item(key = "hint") {
                    Text("Tap a stat for what feeds it and how to level it up.", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }
    }
    detail?.let { StatDetailSheet(it, onDismiss = { open = null }) }
}

@Composable
private fun OverallCard(card: StatCard) {
    val fill = rememberFill(card.progress, 0)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = overallSpoken(card) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(card.label, style = MaterialTheme.typography.titleMedium, color = Muted)
        Text(countText(animatedValue(card.level.toFloat(), Motion.BAR_MS) * fill.entrance), style = MaterialTheme.typography.displayLarge)
        XpBar(fill.progress)
        etaText(card.eta)?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun StatCardView(card: StatCard, delayMs: Int, modifier: Modifier = Modifier) {
    val fill = rememberFill(card.progress, delayMs)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (card.fading) {
                Text(
                    "FADING",
                    style = MaterialTheme.typography.labelMedium.copy(color = Red),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Red.copy(alpha = 0.2f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text("LVL " + countText(animatedValue(card.level.toFloat(), Motion.BAR_MS) * fill.entrance), style = MaterialTheme.typography.headlineMedium)
        }
        XpBar(fill.progress)
        etaText(card.eta)?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

/** A bar's shown fill: fills from empty on open (after [delayMs]) and glides to new values after a refresh. */
private class Fill(val entrance: Float, val progress: Float)

@Composable
private fun rememberFill(progress: Float, delayMs: Int): Fill {
    val entrance by rememberEntrance(Motion.BAR_MS, delayMs)
    return Fill(entrance, animatedValue(progress.coerceIn(0f, 1f), Motion.BAR_MS) * entrance)
}

/** Amber fill over a dark track; [progress] is 0..1. */
@Composable
internal fun XpBar(progress: Float) {
    val p = progress.coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF2A2A2A))) {
        if (p > 0f) Box(Modifier.weight(p).fillMaxSize().background(Amber))
        if (p < 1f) Box(Modifier.weight(1f - p).fillMaxSize())
    }
}
