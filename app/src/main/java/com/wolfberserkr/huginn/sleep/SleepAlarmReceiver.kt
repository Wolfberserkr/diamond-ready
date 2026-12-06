package com.wolfberserkr.huginn.sleep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wolfberserkr.huginn.core.sleep.SleepAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Runs a scheduled sleep action, the countdown's "Not tonight", and reschedules after boot or a clock change. */
class SleepAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        scope.launch {
            try {
                when {
                    action.startsWith(ACTION_ALARM) -> {
                        val a = intent.getStringExtra(EXTRA_ACTION)?.let { runCatching { SleepAction.valueOf(it) }.getOrNull() }
                        val key = intent.getStringExtra(EXTRA_KEY)
                        if (a != null && key != null) SleepActions.perform(context, a, key)
                    }
                    action == ACTION_NOT_TONIGHT -> intent.getStringExtra(EXTRA_DATE)?.let { SleepActions.notTonight(context, it) }
                    else -> SleepScheduler.reschedule(context) // boot, time or timezone changed
                }
            } catch (e: Exception) {
                Log.w("SleepAlarmReceiver", "failed: $action", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "com.wolfberserkr.huginn.SLEEP_ALARM"
        const val ACTION_NOT_TONIGHT = "com.wolfberserkr.huginn.NOT_TONIGHT"
        const val EXTRA_ACTION = "action"
        const val EXTRA_KEY = "key"
        const val EXTRA_DATE = "date"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
