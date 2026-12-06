package com.wolfberserkr.huginn.sleep

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.service.notification.ZenPolicy
import android.util.Log
import androidx.annotation.RequiresApi
import com.wolfberserkr.huginn.MainActivity

/**
 * Huginn's two app-owned Android modes. They leave the owner's own Do Not Disturb settings alone and appear by name
 * in Android's modes list.
 * - [WINDDOWN] (Android 15+ only): no notification filtering, grayscale screen; it lasts through the sleep when
 *   Do Not Disturb is switched off in Sleep options.
 * - [SLEEP] (Android 10+): Do Not Disturb where alarms always ring and starred contacts and repeat callers come
 *   through; on Android 15+ also grayscale (if the owner wants it) and dark theme.
 * Both need Do Not Disturb access; without it every call here does nothing.
 */
class SleepModes(context: Context, private val store: SleepPrefsStore) {
    private val ctx = context.applicationContext
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val grayscaleSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    fun hasAccess(): Boolean = supported && nm.isNotificationPolicyAccessGranted

    /** Switches [mode] on or off, creating (or refreshing) its rule first. False when nothing was switched. */
    suspend fun set(mode: String, on: Boolean, grayscale: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !nm.isNotificationPolicyAccessGranted) return false
        if (mode == WINDDOWN && !grayscaleSupported) return false
        return try {
            val id = ensureRule(mode, grayscale) ?: return false
            nm.setAutomaticZenRuleState(id, Condition(conditionId(mode), label(mode), if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
            true
        } catch (e: Exception) {
            // A device that refuses a rule shape must not crash the alarm receiver; the next reschedule tries again.
            Log.w("SleepModes", "could not switch $mode", e)
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun ensureRule(mode: String, grayscale: Boolean): String? {
        val rule = buildRule(mode, grayscale)
        // Find this mode's rules by condition id, not only by the stored id, so a rule left over from a lost id (or
        // an earlier race) is reused, and any duplicate is removed (removing a rule also ends its Do Not Disturb).
        val mine = nm.automaticZenRules.filterValues { it.conditionId == conditionId(mode) }.keys
        val stored = store.ruleId(mode)
        val keep = stored?.takeIf { it in mine } ?: mine.firstOrNull()
        (mine - setOfNotNull(keep)).forEach { nm.removeAutomaticZenRule(it) }
        if (keep != null) {
            nm.updateAutomaticZenRule(keep, rule)
            if (keep != stored) store.setRuleId(mode, keep)
            return keep
        }
        val id = nm.addAutomaticZenRule(rule) ?: return null
        store.setRuleId(mode, id)
        return id
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildRule(mode: String, grayscale: Boolean): AutomaticZenRule {
        val config = ComponentName(ctx, MainActivity::class.java)
        val filter = if (mode == SLEEP) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        val policy = if (mode == SLEEP) sleepPolicy() else null
        if (grayscaleSupported) return modernRule(mode, grayscale, config, filter, policy)
        return AutomaticZenRule(label(mode), null, config, conditionId(mode), policy, filter, true)
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun modernRule(mode: String, grayscale: Boolean, config: ComponentName, filter: Int, policy: ZenPolicy?): AutomaticZenRule {
        val effects = ZenDeviceEffects.Builder()
            .setShouldDisplayGrayscale(mode == WINDDOWN || grayscale)
            .setShouldUseNightMode(mode == SLEEP)
            .build()
        return AutomaticZenRule.Builder(label(mode), conditionId(mode))
            .setType(if (mode == SLEEP) AutomaticZenRule.TYPE_BEDTIME else AutomaticZenRule.TYPE_OTHER)
            .setConfigurationActivity(config)
            .setInterruptionFilter(filter)
            .apply { if (policy != null) setZenPolicy(policy) }
            .setDeviceEffects(effects)
            .setEnabled(true)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun sleepPolicy(): ZenPolicy = ZenPolicy.Builder()
        .allowAlarms(true)
        .allowCalls(ZenPolicy.PEOPLE_TYPE_STARRED)
        .allowRepeatCallers(true)
        .allowMessages(ZenPolicy.PEOPLE_TYPE_NONE)
        .allowReminders(false)
        .allowEvents(false)
        .allowMedia(false)
        .allowSystem(false)
        .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) allowConversations(ZenPolicy.CONVERSATION_SENDERS_NONE) }
        .build()

    private fun conditionId(mode: String): Uri = Uri.parse("condition://${ctx.packageName}/$mode")
    private fun label(mode: String) = if (mode == SLEEP) "Huginn sleep" else "Huginn wind-down"

    companion object {
        const val WINDDOWN = "winddown"
        const val SLEEP = "sleep"
    }
}
