package com.personalaios.app.enforcer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.personalaios.app.OsApplication
import com.personalaios.app.data.profile.OperatingProfile
import com.personalaios.app.util.Pkt
import java.time.ZonedDateTime

/** Exact daily alarms (PKT) for the profile's critical charge alerts, e.g. 15:45. */
object PowerAlertScheduler {
    const val EXTRA_TIME = "alert_time"
    const val EXTRA_INDEX = "alert_index"

    fun scheduleAll(context: Context, profile: OperatingProfile) {
        profile.loadSheddingPkt.criticalChargeAlertsPkt.forEachIndexed { index, time -> schedule(context, index, time) }
    }

    private fun schedule(context: Context, index: Int, hhmm: String) {
        val time = Pkt.parse(hhmm) ?: return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = ZonedDateTime.now(Pkt.zone)
        var next = now.with(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val intent = Intent(context, PowerAlertReceiver::class.java)
            .putExtra(EXTRA_TIME, hhmm)
            .putExtra(EXTRA_INDEX, index)
        val pi = PendingIntent.getBroadcast(
            context, Notifications.ID_POWER_BASE + index, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = next.toInstant().toEpochMilli()
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun message(hhmm: String): Pair<String, String> = when (hhmm) {
        "15:45" -> "Power ON — charge now" to "Power ON — Charge Laptop, Backup Wi-Fi & Pixel before 5:45 PM blackout"
        "23:50" -> "Power is back — charge overnight" to "Power returned at 23:45. Plug in Laptop, Backup Wi-Fi & Pixel before you sleep."
        else -> "Power alert $hhmm" to "Charge Laptop, Backup Wi-Fi & Pixel while the power is on."
    }
}

class PowerAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val time = intent.getStringExtra(PowerAlertScheduler.EXTRA_TIME) ?: return
        val index = intent.getIntExtra(PowerAlertScheduler.EXTRA_INDEX, 0)
        Notifications.ensureChannels(context)
        val (title, text) = PowerAlertScheduler.message(time)
        Notifications.post(context, Notifications.ID_POWER_BASE + index, Notifications.CH_POWER, title, text, high = true)
        // Re-arm for tomorrow.
        val app = context.applicationContext as? OsApplication ?: return
        PowerAlertScheduler.scheduleAll(context, app.container.profile)
    }
}
