package com.wolfberserkr.huginn.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.work.RefreshDeps
import com.wolfberserkr.huginn.core.work.runRefresh
import com.wolfberserkr.huginn.widget.HuginnWidget

/** Hourly background refresh. Always succeeds: failures are handled inside [runRefresh] and the next period retries. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppGraph.init(applicationContext)
        val notifier = EventNotifier(applicationContext)
        runRefresh(
            RefreshDeps(
                api = AppGraph.api,
                repo = AppGraph.repository,
                weightSync = AppGraph.weightSync,
                marks = DataStoreMarkStore(applicationContext),
                // On SIGNED_OUT, runRefresh raises the auth gate before this redraw, so the widget draws "Sign in".
                updateWidgets = { HuginnWidget().updateAll(applicationContext) },
                notify = { notifier.notify(it) },
                authGate = AppGraph.authGate,
            ),
        )
        return Result.success()
    }
}
