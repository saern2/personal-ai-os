package com.personalaios.app.enforcer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.personalaios.app.MainActivity
import com.personalaios.app.R

object Notifications {
    const val CH_WATCHER = "watcher"
    const val CH_POWER = "power_alerts"
    const val CH_COACH = "coach"

    const val ID_WATCHER = 1
    const val ID_POWER_BASE = 100
    const val ID_DRIFT = 200
    const val ID_RESTART = 201

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_WATCHER, "Focus watcher", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shown while Focus OS watches for blocked apps."
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_POWER, "Power & charge alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Load-shedding charge reminders."
                enableVibration(true)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_COACH, "Coach nudges", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Drift alerts and enforcer status."
            },
        )
    }

    fun openAppIntent(context: Context, requestCode: Int = 0): PendingIntent = PendingIntent.getActivity(
        context, requestCode,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun post(context: Context, id: Int, channel: String, title: String, text: String, high: Boolean = false) {
        if (!Permissions.notificationsEnabled(context)) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (high) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (high) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, id))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Notification permission was revoked between the check and the post.
        }
    }
}
