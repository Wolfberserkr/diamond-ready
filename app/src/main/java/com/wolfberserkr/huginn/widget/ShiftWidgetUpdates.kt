package com.wolfberserkr.huginn.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.sleep.nextShift
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * Keeps the next-shift widget's countdown current: every 15 minutes (inexact) while a shift is within 24 h, and
 * exactly at the next shift's start and end. Nothing is scheduled while no widget is placed.
 */
object ShiftWidgetUpdates {
    private const val TICK_ID = 41_201
    private const val EDGE_ID = 41_202
    private val TICK: Duration = Duration.ofMinutes(15)

    suspend fun schedule(context: Context) {
        val ctx = context.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java)
        ShiftWidget().updateAll(ctx)
        val placed = GlanceAppWidgetManager(ctx).getGlanceIds(ShiftWidget::class.java).isNotEmpty()
        val now = Instant.now()
        val shift = AppGraph.repository.loadCached()?.shifts?.let { nextShift(it, now) }
        am.cancel(pending(ctx, TICK_ID))
        am.cancel(pending(ctx, EDGE_ID))
        if (!placed || shift == null) return
        val edge = if (shift.start.isAfter(now)) shift.start else shift.end
        if (Duration.between(now, edge) <= Duration.ofHours(24)) {
            am.setAndAllowWhileIdle(AlarmManager.RTC, now.plus(TICK).toEpochMilli(), pending(ctx, TICK_ID))
        }
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC, edge.toEpochMilli(), pending(ctx, EDGE_ID))
        else am.setAndAllowWhileIdle(AlarmManager.RTC, edge.toEpochMilli(), pending(ctx, EDGE_ID))
    }

    private fun pending(ctx: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, id, Intent(ctx, ShiftWidgetTickReceiver::class.java).setAction("$ACTION.$id"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    const val ACTION = "com.wolfberserkr.huginn.SHIFT_WIDGET_TICK"
}

/** Redraws the next-shift widget and schedules the next update. */
class ShiftWidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                AppGraph.init(context.applicationContext)
                ShiftWidgetUpdates.schedule(context)
            } catch (e: Exception) {
                android.util.Log.w("ShiftWidget", "update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
