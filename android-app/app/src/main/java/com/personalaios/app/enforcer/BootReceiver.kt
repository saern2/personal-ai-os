package com.personalaios.app.enforcer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personalaios.app.OsApplication

/** After reboot or app update: re-arm the power alarms and restart the watcher. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as? OsApplication ?: return
        Notifications.ensureChannels(context)
        PowerAlertScheduler.scheduleAll(context, app.container.profile)
        if (!Permissions.canEnforce(context)) return
        if (!AppWatcherService.start(context)) {
            // Android refused a background foreground-service start: ask for one tap instead.
            Notifications.post(
                context, Notifications.ID_RESTART, Notifications.CH_COACH,
                "Tap to turn Focus Shield back on",
                "Focus Shield could not start by itself after the restart. Tap to turn blocking back on.",
                high = true,
            )
        }
    }
}
