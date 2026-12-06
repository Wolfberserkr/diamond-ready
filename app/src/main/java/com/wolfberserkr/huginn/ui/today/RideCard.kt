package com.wolfberserkr.huginn.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.insights.heatLines
import com.wolfberserkr.huginn.core.ride.rideCard
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/** Jarvis's best ride window (today, or tomorrow once today's has passed), how it will feel, UV / rain warnings and heat acclimation. */
@Composable
fun RideCard(snapshot: Snapshot?) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }
    val card = snapshot?.let { rideCard(it, now, ZoneId.systemDefault()) } ?: return

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ride", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            Text(card.footnote, style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        Text(card.heading, style = MaterialTheme.typography.bodyLarge)
        card.lines.forEach { line ->
            val warning = line.startsWith("UV") || line.startsWith("Rain")
            Text(line, style = MaterialTheme.typography.bodyLarge, color = if (warning) Amber else Muted)
        }
        heatLines(snapshot).forEachIndexed { i, line ->
            Text(line, style = MaterialTheme.typography.bodyLarge, color = if (i == 0) Muted else Amber)
        }
    }
}
