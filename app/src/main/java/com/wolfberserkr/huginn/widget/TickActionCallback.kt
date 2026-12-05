package com.wolfberserkr.huginn.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.wolfberserkr.huginn.AppGraph
import kotlinx.coroutines.CancellationException

val ItemIdKey = ActionParameters.Key<String>("itemId")

/** Toggles a checklist item from the widget: tick on the server, store the returned day, redraw. */
class TickActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val itemId = parameters[ItemIdKey] ?: return
        val repo = AppGraph.repository
        try {
            val snap = repo.snapshot.value ?: repo.loadCached()
            val item = snap?.today?.checklist?.firstOrNull { it.id == itemId }
            val row = if (item != null) AppGraph.api.tick(itemId, !item.done) else null
            if (row != null) repo.replaceToday(row) else repo.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The widget cannot show a banner; resync with the server instead.
            try {
                repo.refresh()
            } catch (c: CancellationException) {
                throw c
            }
        }
        HuginnWidget().updateAll(context)
    }
}
