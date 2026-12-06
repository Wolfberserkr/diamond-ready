package com.wolfberserkr.huginn.sleep

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.core.sleep.SleepAction
import com.wolfberserkr.huginn.core.sleep.SleepAlarm
import com.wolfberserkr.huginn.core.sleep.SleepMode
import com.wolfberserkr.huginn.core.sleep.idleModes
import com.wolfberserkr.huginn.core.sleep.sleepAlarms
import com.wolfberserkr.huginn.widget.ShiftWidgetUpdates
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * Turns the cached plan into exact alarms (see [sleepAlarms]). Called after every new snapshot, at app start, after
 * boot and clock changes, after a Sleep options change, and after "Not tonight". Idempotent: each alarm id is reused,
 * ids no longer wanted are cancelled, an action due now runs at once, and a mode with no period under way is switched off.
 */
object SleepScheduler {
    /** Shared with [SleepActions.perform], so a rule is never created twice by an alarm and a reschedule at once. */
    internal val lock = Mutex()

    /** Every id [sleepAlarms] can produce (41001–41007). */
    private val ALL_IDS = (41_001..41_007).toList()

    suspend fun reschedule(context: Context) = lock.withLock {
        val ctx = context.applicationContext
        AppGraph.init(ctx)
        try {
            val store = SleepPrefsStore(ctx)
            val modes = SleepModes(ctx, store)
            val snapshot = AppGraph.repository.loadCached()
            val now = Instant.now()
            val prefs = store.prefs().let {
                // Without Do Not Disturb access (or below Android 15 for grayscale) those switches are off in effect.
                it.copy(dnd = it.dnd && modes.hasAccess(), grayscale = it.grayscale && modes.hasAccess() && modes.grayscaleSupported)
            }
            val plans = snapshot?.plans.orEmpty()
            val skipped = store.skipped()
            val alarms = sleepAlarms(plans, now, prefs, skipped, store.started())
            val am = ctx.getSystemService(AlarmManager::class.java)

            val due = alarms.filter { !it.at.isAfter(now.plusSeconds(5)) }
            val later = alarms - due.toSet()
            ALL_IDS.filter { id -> later.none { it.id == id } }.forEach { id -> existing(ctx, id)?.let(am::cancel) }
            later.forEach { set(am, it.at.toEpochMilli(), pending(ctx, it)) }

            // A mode with no period under way is switched off now, even if a later period of it is scheduled: its own
            // period may have moved, vanished, or ended while the phone was off.
            val idle = idleModes(plans, now, prefs, skipped)
            if (SleepMode.WINDDOWN in idle) modes.set(SleepModes.WINDDOWN, on = false, grayscale = false)
            if (SleepMode.SLEEP in idle) modes.set(SleepModes.SLEEP, on = false, grayscale = false)
            due.forEach { SleepActions.performLocked(ctx, it.action, it.key) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SleepScheduler", "reschedule failed", e)
        }
        try {
            ShiftWidgetUpdates.schedule(ctx)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SleepScheduler", "shift widget update failed", e) // best effort, like the other widget
        }
    }

    private fun set(am: AlarmManager, at: Long, pi: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun intent(ctx: Context, id: Int) = Intent(ctx, SleepAlarmReceiver::class.java).setAction("${SleepAlarmReceiver.ACTION_ALARM}.$id")

    private fun pending(ctx: Context, a: SleepAlarm): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, a.id,
            intent(ctx, a.id).putExtra(SleepAlarmReceiver.EXTRA_ACTION, a.action.name).putExtra(SleepAlarmReceiver.EXTRA_KEY, a.key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun existing(ctx: Context, id: Int): PendingIntent? =
        PendingIntent.getBroadcast(ctx, id, intent(ctx, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
}
