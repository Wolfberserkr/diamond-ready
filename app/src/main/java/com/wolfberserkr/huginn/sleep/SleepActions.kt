package com.wolfberserkr.huginn.sleep

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wolfberserkr.huginn.AppGraph
import com.wolfberserkr.huginn.MainActivity
import com.wolfberserkr.huginn.R
import com.wolfberserkr.huginn.core.sleep.SleepAction
import com.wolfberserkr.huginn.core.sleep.countdownText
import com.wolfberserkr.huginn.core.sleep.countdownTitle
import com.wolfberserkr.huginn.core.sleep.nextSleep
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** What each alarm does: post the countdown, or switch one of the two modes. */
object SleepActions {
    const val CHANNEL_ID = "sleep"
    private const val NOTIFICATION_ID = 41_100

    /** From an alarm: runs under the scheduler's lock. */
    suspend fun perform(context: Context, action: SleepAction, key: String) =
        SleepScheduler.lock.withLock { performLocked(context, action, key) }

    /** Caller holds [SleepScheduler.lock]. */
    internal suspend fun performLocked(context: Context, action: SleepAction, key: String) {
        val ctx = context.applicationContext
        AppGraph.init(ctx)
        val store = SleepPrefsStore(ctx)
        val modes = SleepModes(ctx, store)
        val grayscale = store.prefs().grayscale
        // A period counts as started only when its notification or mode actually came on, so a later reschedule
        // (after access is granted, say) can still start it.
        when (action) {
            SleepAction.COUNTDOWN -> if (postCountdown(ctx)) store.markStarted(key)
            SleepAction.WINDDOWN_ON -> if (modes.set(SleepModes.WINDDOWN, true, grayscale)) store.markStarted(key)
            SleepAction.WINDDOWN_OFF -> modes.set(SleepModes.WINDDOWN, false, grayscale)
            SleepAction.SLEEP_ON -> if (modes.set(SleepModes.SLEEP, true, grayscale)) store.markStarted(key)
            SleepAction.SLEEP_OFF -> modes.set(SleepModes.SLEEP, false, grayscale)
        }
    }

    /** "Not tonight": skip this sleep's modes, drop the countdown, and reschedule (which switches wind-down off now). */
    suspend fun notTonight(context: Context, date: String) {
        val ctx = context.applicationContext
        SleepPrefsStore(ctx).skip(date)
        NotificationManagerCompat.from(ctx).cancel(NOTIFICATION_ID)
        SleepScheduler.reschedule(ctx)
    }

    /** True when the countdown was posted. */
    private suspend fun postCountdown(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val now = Instant.now()
        val sleep = nextSleep(AppGraph.repository.loadCached()?.plans.orEmpty(), now) ?: return false
        if (!sleep.bed.isAfter(now)) return false
        val zone = ZoneId.systemDefault()
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val skip = PendingIntent.getBroadcast(
            ctx, NOTIFICATION_ID,
            Intent(ctx, SleepAlarmReceiver::class.java).setAction(SleepAlarmReceiver.ACTION_NOT_TONIGHT).putExtra(SleepAlarmReceiver.EXTRA_DATE, sleep.date),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_huginn)
            .setContentTitle(countdownTitle(sleep, zone))
            .setContentText(countdownText(sleep, zone))
            .setWhen(sleep.bed.toEpochMilli())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(Duration.between(now, sleep.bed).toMillis())
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .addAction(0, "Not tonight", skip)
            .build()
        return try {
            NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, n)
            true
        } catch (e: SecurityException) {
            false // permission revoked between the check and the post
        }
    }

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Sleep", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Wind-down countdown to lights out"
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }
}
