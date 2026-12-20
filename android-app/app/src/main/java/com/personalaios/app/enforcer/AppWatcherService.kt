package com.personalaios.app.enforcer

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.personalaios.app.OsApplication
import com.personalaios.app.R
import com.personalaios.app.di.AppContainer
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground-app watcher. Polls UsageStats about once a second, but only while the screen is on;
 * when the screen turns off the loop is cancelled and the service does nothing.
 */
class AppWatcherService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var c: AppContainer
    private lateinit var overlay: OverlayController
    private var pollJob: Job? = null
    private var receiverRegistered = false

    @Volatile private var blocked: Set<String> = emptySet()
    private var labels: Map<String, String> = emptyMap()
    private var exempt: Set<String> = emptySet()

    // Stateful foreground tracking: the last ACTIVITY_RESUMED wins and is remembered for as long as
    // the user stays in that app, however long that is.
    private var lastKnownForegroundPackage: String? = null
    private var lastKnownForegroundClass: String? = null
    private var lastEventQueryMs = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> startPolling()
                Intent.ACTION_SCREEN_OFF -> stopPolling()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        c = (application as OsApplication).container
        overlay = OverlayController(this, c, scope)
        Notifications.ensureChannels(this)
        if (!enterForeground()) {
            stopSelf()
            return
        }
        running = true
        exempt = Exempt.packages(this)
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        scope.launch {
            c.db.blockedAppDao().observe().collect { rows ->
                blocked = rows.map { it.packageName }.toSet()
                labels = rows.associate { it.packageName to it.label }
            }
        }
        scope.launch { c.store.loadCache() }
        if (getSystemService(PowerManager::class.java)?.isInteractive != false) startPolling()
    }

    private fun enterForeground(): Boolean {
        val notification = NotificationCompat.Builder(this, Notifications.CH_WATCHER)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle("Focus Shield is on")
            .setContentText("Blocked apps are covered while the screen is on.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(Notifications.openAppIntent(this))
            .build()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(Notifications.ID_WATCHER, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifications.ID_WATCHER, notification)
            }
            true
        } catch (_: IllegalStateException) {
            false // ForegroundServiceStartNotAllowedException
        } catch (_: SecurityException) {
            false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TEST_GATE && running) overlay.showTest()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        stopPolling()
        if (receiverRegistered) runCatching { unregisterReceiver(screenReceiver) }
        if (::overlay.isInitialized) overlay.hide()
        scope.cancel()
        super.onDestroy()
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        lastEventQueryMs = 0L // forces a fresh 10-minute lookback seed
        pollJob = scope.launch {
            while (isActive) {
                runCatching { tick() }
                delay(POLL_MS)
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private suspend fun tick() {
        if (!Permissions.hasUsageAccess(this)) return
        withContext(Dispatchers.Default) { readForegroundEvents() }
        if (overlay.isTest) return
        if (!c.prefs.shieldEnabled.value) {
            // Focus Shield is switched off: nothing is covered.
            if (overlay.mode != null) overlay.hide()
            return
        }
        val pkg = lastKnownForegroundPackage ?: return

        val now = Pkt.now()
        val block = c.store.activeBlockNow()
        // A Masjid anchor window is never a Hard Lock, whatever the roadmap says.
        val hardActive = block?.isHard == true &&
            c.profile.antiDistractionRules.hardLockDuringExecutionBlocks &&
            c.engine.masjidWindow(now) == null

        val decision = LockDecider.decide(
            pkg = pkg,
            className = lastKnownForegroundClass,
            ownPackage = packageName,
            exempt = exempt,
            blocked = blocked,
            hardBlockActive = hardActive,
            softFrictionAllDay = c.profile.antiDistractionRules.softFrictionAllDay,
            hasHardPass = c.passes.hasHardPass(pkg),
            hasSoftPass = c.passes.hasSoftPass(pkg),
        )
        when (decision) {
            LockDecision.ALLOW -> if (overlay.mode != null) overlay.hide()
            LockDecision.SOFT_FRICTION -> overlay.showSoft(pkg, labelFor(pkg), block)
            LockDecision.HARD_LOCK -> overlay.showHard(pkg, labelFor(pkg), block)
        }
    }

    private fun labelFor(pkg: String): String {
        labels[pkg]?.let { return it }
        if (LockDecider.isUninstallSurface(pkg, lastKnownForegroundClass)) return "Uninstalling Focus OS"
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    /** Reads new usage events since the last query; seeds with a 10-minute lookback. */
    private fun readForegroundEvents() {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val from = if (lastEventQueryMs == 0L) now - SEED_LOOKBACK_MS else lastEventQueryMs - OVERLAP_MS
        val events = usm.queryEvents(from, now) ?: return
        val e = UsageEvents.Event()
        var pkg = lastKnownForegroundPackage
        var cls = lastKnownForegroundClass
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    pkg = e.packageName
                    cls = e.className
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    // A pause alone does not change who is in front: the next ACTIVITY_RESUMED does.
                    // Keeping the last value means a user parked in a blocked app stays covered.
                }
            }
        }
        lastKnownForegroundPackage = pkg
        lastKnownForegroundClass = cls
        lastEventQueryMs = now
    }

    companion object {
        const val ACTION_TEST_GATE = "com.personalaios.app.TEST_GATE"
        private const val POLL_MS = 1000L
        private const val SEED_LOOKBACK_MS = 10 * 60_000L
        private const val OVERLAP_MS = 1500L

        @Volatile var running: Boolean = false
            private set

        /**
         * Starts the watcher. Returns false if Android refused (background start restrictions,
         * i.e. ForegroundServiceStartNotAllowedException) or the permissions are missing.
         */
        fun start(context: Context, action: String? = null): Boolean {
            if (!Permissions.canEnforce(context)) return false
            return try {
                ContextCompat.startForegroundService(context, Intent(context, AppWatcherService::class.java).setAction(action))
                true
            } catch (_: IllegalStateException) {
                false // ForegroundServiceStartNotAllowedException extends IllegalStateException
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
