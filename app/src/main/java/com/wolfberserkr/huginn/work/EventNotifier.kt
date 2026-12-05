package com.wolfberserkr.huginn.work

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
import com.wolfberserkr.huginn.MainActivity
import com.wolfberserkr.huginn.R
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.work.notificationText

/** Raises local notifications for new `huginn_events`: one channel "Huginn", grouped, with a summary when several. */
class EventNotifier(context: Context) {
    private val context = context.applicationContext

    fun notify(events: List<EventRow>) {
        if (events.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return // not granted: skip quietly; the mark still advances so we do not replay later
        ensureChannel()
        val nm = NotificationManagerCompat.from(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        events.forEach { e ->
            try { // one bad event must not hide the others
                val (title, body) = notificationText(e)
                val n = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_huginn)
                    .setContentTitle(title)
                    .apply { if (body.isNotEmpty()) setContentText(body) }
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setGroup(GROUP)
                    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                    .build()
                nm.notify(EVENT_TAG, e.id.hashCode(), n)
            } catch (ex: SecurityException) {
                // permission revoked mid-run
            } catch (ex: RuntimeException) {
                // skip this event
            }
        }
        if (events.size > 1) {
            val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_huginn)
                .setContentTitle("Huginn")
                .setContentText("${events.size} new updates")
                .setStyle(NotificationCompat.InboxStyle().also { s -> events.forEach { s.addLine(notificationText(it).first) } })
                .setContentIntent(open)
                .setAutoCancel(true)
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                .build()
            nm.notify(SUMMARY_TAG, SUMMARY_ID, summary)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Huginn", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private companion object {
        const val CHANNEL_ID = "huginn"
        const val GROUP = "huginn_events"
        // Separate tags keep the summary's id from ever colliding with an event's hash-derived id.
        const val EVENT_TAG = "huginn-event"
        const val SUMMARY_TAG = "huginn-summary"
        const val SUMMARY_ID = 1
    }
}
