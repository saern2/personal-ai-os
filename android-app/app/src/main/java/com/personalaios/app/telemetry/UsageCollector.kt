package com.personalaios.app.telemetry

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.BatteryManager
import com.personalaios.app.data.remote.AppUsageDto

/** Aggregates UsageStatsManager events into per-app foreground time, launches and unlock count. */
class UsageCollector(private val context: Context) {
    data class Snapshot(val apps: List<AppUsageDto>, val unlockCount: Int)

    fun collect(fromMs: Long, toMs: Long): Snapshot {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return Snapshot(emptyList(), 0)
        val events = usm.queryEvents(fromMs, toMs) ?: return Snapshot(emptyList(), 0)
        val e = UsageEvents.Event()
        val resumedAt = HashMap<String, Long>()
        val duration = HashMap<String, Long>()
        val launches = HashMap<String, Int>()
        var unlocks = 0
        var lastPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    resumedAt[pkg] = e.timeStamp
                    if (pkg != lastPkg) {
                        launches[pkg] = (launches[pkg] ?: 0) + 1
                        lastPkg = pkg
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    resumedAt.remove(pkg)?.let { start -> duration[pkg] = (duration[pkg] ?: 0L) + (e.timeStamp - start) }
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
            }
        }
        val pm = context.packageManager
        val apps = duration.entries
            .filter { it.value >= 5_000 && it.key != context.packageName }
            .sortedByDescending { it.value }
            .take(40)
            .map { (pkg, ms) ->
                val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                AppUsageDto(appPackage = pkg, appName = name, foregroundSeconds = ms / 1000, launchCount = launches[pkg] ?: 0)
            }
        return Snapshot(apps, unlocks)
    }

    companion object {
        fun batteryPercent(context: Context): Int =
            context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    }
}
