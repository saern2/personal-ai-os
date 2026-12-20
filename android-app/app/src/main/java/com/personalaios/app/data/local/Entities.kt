package com.personalaios.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Last dashboard JSON from n8n: the offline source for the UI and for today's lock rules. */
@Entity(tableName = "cached_dashboard")
data class CachedDashboardEntity(
    @PrimaryKey val id: Int = 0,
    val json: String,
    val fetchedAt: Long,
)

@Entity(tableName = "blocked_apps")
data class BlockedAppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
)

@Entity(tableName = "telemetry_queue")
data class TelemetryBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val json: String,
    val createdAt: Long,
)

@Entity(tableName = "unlock_logs")
data class UnlockLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val atMillis: Long,
    val atPkt: String,
    val appPackage: String,
    val appName: String,
    val blockId: String,
    val answersJson: String,
    /** APPROVE | CHALLENGE | OFFLINE_PASS | BREACH | STAYED_LOCKED */
    val decision: String,
    val approvedMinutes: Int,
    /** ONLINE | OFFLINE */
    val mode: String,
    val synced: Boolean,
)

@Entity(tableName = "coach_reports")
data class CoachReportEntity(
    @PrimaryKey val id: String,
    val json: String,
    val createdAt: Long,
)
