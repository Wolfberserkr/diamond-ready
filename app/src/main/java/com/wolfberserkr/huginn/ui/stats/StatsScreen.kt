package com.wolfberserkr.huginn.ui.stats

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wolfberserkr.huginn.core.ui.StatCard
import com.wolfberserkr.huginn.core.ui.overall
import com.wolfberserkr.huginn.core.ui.statCards
import com.wolfberserkr.huginn.ui.SnapshotViewModel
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
            total?.let { item { OverallCard(it) } }
            items(cards, key = { it.key }) { StatCardView(it) }
        }
    }
}

@Composable
private fun OverallCard(card: StatCard) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(card.label, style = MaterialTheme.typography.titleMedium, color = Muted)
        Text(card.level.toString(), style = MaterialTheme.typography.displayLarge)
        XpBar(card.progress)
        etaText(card.eta)?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun StatCardView(card: StatCard) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            Text("LVL ${card.level}", style = MaterialTheme.typography.headlineMedium)
        }
        XpBar(card.progress)
        etaText(card.eta)?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    }
}

/** Amber fill over a dark track; [progress] is 0..1. */
@Composable
private fun XpBar(progress: Float) {
    val p = progress.coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF2A2A2A))) {
        if (p > 0f) Box(Modifier.weight(p).fillMaxSize().background(Amber))
        if (p < 1f) Box(Modifier.weight(1f - p).fillMaxSize())
    }
}
