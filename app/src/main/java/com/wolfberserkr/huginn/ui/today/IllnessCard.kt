package com.wolfberserkr.huginn.ui.today

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.insights.illnessCard
import com.wolfberserkr.huginn.ui.theme.Amber
import java.time.Instant
import java.time.ZoneId

/** Amber "Possible illness" card when resting HR, HRV and breathing together drift from the owner's normal. */
@Composable
fun IllnessCard(snapshot: Snapshot?) {
    val card = snapshot?.let { illnessCard(it, Instant.now(), ZoneId.systemDefault()) } ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Amber, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(card.title, style = MaterialTheme.typography.titleMedium, color = Amber)
        card.lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
}
