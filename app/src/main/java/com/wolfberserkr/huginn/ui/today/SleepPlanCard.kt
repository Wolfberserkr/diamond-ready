package com.wolfberserkr.huginn.ui.today

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.sleep.planCard
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Jarvis's plan for the next sleep: shift, nap, last caffeine, lights out, with one-tap alarms. */
@Composable
fun SleepPlanCard(snapshot: Snapshot?) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }
    val card = snapshot?.let { planCard(it, now, ZoneId.systemDefault()) }
    var options by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep plan", style = MaterialTheme.typography.titleMedium, color = Muted, modifier = Modifier.weight(1f))
            card?.heading?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Muted) }
        }
        if (card == null || card.lines.isEmpty()) {
            Text("No plan from Jarvis yet.", style = MaterialTheme.typography.bodyLarge, color = Muted)
        } else {
            card.lines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line.label, style = MaterialTheme.typography.bodyLarge, color = Muted, modifier = Modifier.width(120.dp))
                    Text(line.value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    line.alarm?.let { t ->
                        TextButton(onClick = { setAlarm(context, t, if (line.label == "Nap") "Huginn: nap" else "Huginn: wake") }) {
                            Text("Alarm ${HM.format(t)}", color = Amber)
                        }
                    }
                }
            }
        }
        TextButton(onClick = { options = true }) { Text("Sleep options", color = Amber) }
    }
    if (options) SleepOptionsSheet(onDismiss = { options = false })
}

/** Hands the time to the clock app; the clock app sets the next occurrence of it, so it's offered only within 24 h. */
private fun setAlarm(context: Context, time: LocalTime, label: String) {
    val hm = HM.format(time)
    val intent = Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
        .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
        .putExtra(AlarmClock.EXTRA_MESSAGE, label)
        .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    try {
        context.startActivity(intent)
        Toast.makeText(context, "Alarm set for $hm.", Toast.LENGTH_SHORT).show()
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Couldn't set the alarm. Set it for $hm in your clock app.", Toast.LENGTH_LONG).show()
    }
}
