package com.wolfberserkr.huginn.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.ui.DETAIL_WINDOW_DAYS
import com.wolfberserkr.huginn.core.ui.SourceLine
import com.wolfberserkr.huginn.core.ui.StatDetail
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import com.wolfberserkr.huginn.ui.theme.OnDark
import com.wolfberserkr.huginn.ui.theme.Red

/** What feeds a stat, where its XP came from lately, and how to level it up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatDetailSheet(detail: StatDetail, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(detail.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                Text("LVL ${detail.level}", style = MaterialTheme.typography.headlineMedium, color = Amber)
            }
            XpBar(detail.progress)
            Text(detail.toNext, style = MaterialTheme.typography.labelMedium, color = Muted)
            detail.fading?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Red) }
            Text(detail.tracks, style = MaterialTheme.typography.bodyLarge)

            Section("EARNS XP")
            detail.earns.forEach { Bullet(it, Muted) }

            Section("LAST $DETAIL_WINDOW_DAYS DAYS")
            val total = detail.total
            if (total == null) {
                Text("XP history isn't loaded yet. Pull down on Stats to refresh.", style = MaterialTheme.typography.bodyLarge, color = Muted)
            } else {
                detail.recent.forEach { SourceRow(it) }
                Row {
                    Text("Total", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                    Text(total, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = Amber)
                }
            }

            Section("HOW TO LEVEL UP")
            detail.tips.forEach { Bullet(it, OnDark, marker = "→", markerColor = Amber) }
            detail.standing.forEach { Bullet(it, Muted) }
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(6.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = Muted)
}

@Composable
private fun Bullet(text: String, color: Color, marker: String = "•", markerColor: Color = Muted) {
    Row {
        Text(marker, style = MaterialTheme.typography.bodyLarge, color = markerColor)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun SourceRow(line: SourceLine) {
    val color = if (line.muted) Muted else OnDark
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(line.label, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f))
        Text("${line.count}×", style = MaterialTheme.typography.bodyLarge, color = Muted)
        Spacer(Modifier.width(16.dp))
        Text(line.xp, style = MaterialTheme.typography.bodyLarge, color = if (line.muted) Muted else Amber, modifier = Modifier.width(56.dp))
    }
}
