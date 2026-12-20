package com.personalaios.app.telemetry

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personalaios.app.OsApplication
import com.personalaios.app.data.local.TelemetryBatchEntity
import com.personalaios.app.data.remote.OsJson
import com.personalaios.app.data.remote.TelemetrySyncRequest
import com.personalaios.app.data.remote.UnlockLogDto
import com.personalaios.app.enforcer.Notifications
import com.personalaios.app.enforcer.Permissions
import com.personalaios.app.util.Pkt
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Every 60 minutes: batch usage telemetry into Room, then try to push the queue to n8n. */
class TelemetrySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OsApplication ?: return Result.success()
        val c = app.container
        val dao = c.db.telemetryDao()
        val now = System.currentTimeMillis()

        if (Permissions.hasUsageAccess(applicationContext)) {
            val last = c.prefs.lastTelemetryMillis
            val from = if (last <= 0L) now - HOUR_MS else last.coerceAtLeast(now - 24 * HOUR_MS)
            val snapshot = UsageCollector(applicationContext).collect(from, now)
            val request = TelemetrySyncRequest(
                windowStartPkt = pkt(from),
                windowEndPkt = pkt(now),
                batteryPercent = UsageCollector.batteryPercent(applicationContext),
                unlockCount = snapshot.unlockCount,
                apps = snapshot.apps,
            )
            dao.enqueue(TelemetryBatchEntity(json = OsJson.encodeToString(TelemetrySyncRequest.serializer(), request), createdAt = now))
            c.prefs.lastTelemetryMillis = now
        }
        dao.prune(now - 3 * 24 * HOUR_MS)

        // Push the queue, oldest first. Stop at the first failure and keep the rest for next hour.
        val logDao = c.db.unlockLogDao()
        val blocked = runCatching { c.db.blockedAppDao().packages() }.getOrDefault(emptyList())
        for (batch in dao.pending()) {
            val logs = logDao.unsynced()
            val request = runCatching { OsJson.decodeFromString(TelemetrySyncRequest.serializer(), batch.json) }.getOrNull()
            if (request == null) {
                dao.delete(batch.id)
                continue
            }
            val body = request.copy(
                blockedPackages = blocked,
                unlockLogs = logs.map {
                    UnlockLogDto(
                        atPkt = it.atPkt, appPackage = it.appPackage, appName = it.appName, blockId = it.blockId,
                        answers = runCatching { OsJson.decodeFromString(ListSerializer(String.serializer()), it.answersJson) }.getOrDefault(emptyList()),
                        decision = it.decision, approvedMinutes = it.approvedMinutes, mode = it.mode,
                    )
                },
            )
            val response = try {
                c.repos.current().syncTelemetry(body)
            } catch (e: Exception) {
                break
            }
            dao.delete(batch.id)
            if (logs.isNotEmpty()) logDao.markSynced(logs.map { it.id })
            response.driftAlert?.let { alert ->
                Notifications.ensureChannels(applicationContext)
                Notifications.post(
                    applicationContext, Notifications.ID_DRIFT, Notifications.CH_COACH,
                    "Heads up", listOf(alert.message, alert.suggestedAction).filter { it.isNotBlank() }.joinToString(" "),
                    high = true,
                )
            }
        }
        return Result.success()
    }

    private fun pkt(ms: Long): String {
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), Pkt.zone)
        return "${t.toLocalDate()} ${Pkt.format(t.toLocalTime())}"
    }

    companion object {
        private const val HOUR_MS = 60 * 60_000L
        private const val NAME = "telemetry_sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TelemetrySyncWorker>(60, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
