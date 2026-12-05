package com.wolfberserkr.huginn.ui.today

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.data.WeighIn
import com.wolfberserkr.huginn.core.health.HcStatus
import com.wolfberserkr.huginn.core.health.typedSaveMessage
import com.wolfberserkr.huginn.core.health.typedWeighInDate
import com.wolfberserkr.huginn.core.health.validateTypedKg
import com.wolfberserkr.huginn.core.health.weighInSheetState
import com.wolfberserkr.huginn.health.HealthPermissions
import com.wolfberserkr.huginn.ui.theme.Muted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant

/** Weigh-in entry: Sync from Health Connect (when installed) plus an always-present typed kg field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeighInSheet(onDismiss: () -> Unit) {
    // App-level scope: dismissing the sheet must not cancel an in-flight upload, compute or refresh.
    val scope = AppGraph.appScope
    val uiScope = rememberCoroutineScope() // only for launching the permission UI on the main thread
    var status by remember { mutableStateOf<HcStatus?>(null) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun refreshStatus() { status = AppGraph.weightSync.availability() }

    /** compute, then a snapshot refresh (as pull-to-refresh does) so the weigh item ticks. */
    suspend fun afterUpload() {
        AppGraph.api.compute()
        AppGraph.repository.refresh()
    }

    fun run(block: suspend () -> String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                message = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Something went wrong"
            } finally {
                busy = false
            }
        }
    }

    suspend fun syncNow(): String {
        val added = AppGraph.weightSync.sync()
        if (added > 0) afterUpload()
        refreshStatus()
        return if (added > 0) typedSaveMessage(added) else "No new weigh-ins found"
    }

    val permissionLauncher = rememberLauncherForActivityResult(HealthPermissions.requestContract()) { granted ->
        if (HealthPermissions.WEIGHT in granted) {
            run { syncNow() }
        } else {
            scope.launch { refreshStatus() }
            message = "Health Connect access was not granted"
        }
    }

    LaunchedEffect(Unit) { refreshStatus() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Weigh-in", style = MaterialTheme.typography.headlineMedium)
            val sheet = status?.let(::weighInSheetState)
            if (sheet?.showSync == true) {
                if (status == HcStatus.NO_PERMISSION) {
                    Button(
                        onClick = { uiScope.launch { permissionLauncher.launch(AppGraph.weightSync.permissionsToRequest()) } },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Grant Health Connect access") }
                } else {
                    Button(onClick = { run { syncNow() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Sync from Health Connect")
                    }
                    if (sheet.showBackgroundPrompt) {
                        OutlinedButton(
                            onClick = { uiScope.launch { permissionLauncher.launch(AppGraph.weightSync.permissionsToRequest()) } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Allow background sync") }
                        Text("Lets Huginn pick up weigh-ins while the app is closed.", style = MaterialTheme.typography.labelMedium, color = Muted)
                    }
                }
            }
            if (sheet == null || sheet.showTyped) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Weight (kg)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = typed.isNotBlank() && validateTypedKg(typed) == null,
                    supportingText = { Text("40 to 250 kg", color = Muted) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val kg = validateTypedKg(typed)
                OutlinedButton(
                    onClick = {
                        val value = kg ?: return@OutlinedButton
                        run {
                            val added = AppGraph.api.uploadWeights(listOf(WeighIn(typedWeighInDate(Instant::now), value)))
                            afterUpload()
                            typed = ""
                            typedSaveMessage(added)
                        }
                    },
                    enabled = kg != null && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save weigh-in") }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}
