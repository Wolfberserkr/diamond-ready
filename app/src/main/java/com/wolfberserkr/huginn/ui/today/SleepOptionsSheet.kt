package com.wolfberserkr.huginn.ui.today

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.sleep.SleepPrefs
import com.wolfberserkr.huginn.sleep.SleepModes
import com.wolfberserkr.huginn.sleep.SleepPrefsStore
import com.wolfberserkr.huginn.sleep.SleepScheduler
import com.wolfberserkr.huginn.ui.theme.Amber
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlinx.coroutines.launch

/** The countdown, Do Not Disturb and grayscale switches. The last two need Do Not Disturb access. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepOptionsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember { SleepPrefsStore(context) }
    val modes = remember { SleepModes(context, store) }
    val prefs by store.prefs.collectAsStateWithLifecycle(initialValue = SleepPrefs())
    var access by remember { mutableStateOf(modes.hasAccess()) }
    LifecycleResumeEffect(Unit) {
        access = modes.hasAccess() // back from the settings page
        onPauseOrDispose { }
    }
    LaunchedEffect(access) { if (access) SleepScheduler.reschedule(context) }

    // App scope: a change made just before the sheet closes still reschedules.
    fun change(block: suspend () -> Unit) {
        AppGraph.appScope.launch {
            block()
            SleepScheduler.reschedule(context)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Sleep options", style = MaterialTheme.typography.headlineMedium)
            SwitchRow("Wind-down countdown", prefs.countdown, enabled = true) { on -> change { store.setCountdown(on) } }
            if (modes.supported) {
                SwitchRow("Do Not Disturb during sleep and naps", prefs.dnd && access, enabled = access) { on -> change { store.setDnd(on) } }
                if (modes.grayscaleSupported) {
                    SwitchRow("Grayscale during wind-down and sleep", prefs.grayscale && access, enabled = access) { on -> change { store.setGrayscale(on) } }
                }
                if (!access) {
                    Text(
                        "Huginn needs Do Not Disturb access to switch these on. Alarms always ring.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Muted,
                    )
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Grant access", color = Amber) }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
