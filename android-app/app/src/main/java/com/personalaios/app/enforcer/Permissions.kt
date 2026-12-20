package com.personalaios.app.enforcer

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.app.NotificationManagerCompat

object Permissions {
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun adminComponent(context: Context) = ComponentName(context, OsDeviceAdminReceiver::class.java)

    fun isDeviceAdmin(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(adminComponent(context)) == true

    fun ignoresBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    fun notificationsEnabled(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** The watcher needs both of these to do anything useful. */
    fun canEnforce(context: Context): Boolean = hasUsageAccess(context) && hasOverlay(context)
}

/** Packages that are never blocked, whatever the user picks: brick-safety. */
object Exempt {
    private val static = setOf(
        "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.dialer",
        "com.google.android.dialer", "com.android.emergency", "com.google.android.apps.safetyhub",
        "com.android.server.telecom", "com.google.android.permissioncontroller", "com.android.permissioncontroller",
    )

    fun packages(context: Context): Set<String> {
        val out = HashSet(static)
        out += context.packageName
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName?.let { out += it }
        }
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { out += it } }
        return out
    }
}
