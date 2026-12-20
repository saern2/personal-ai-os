package com.personalaios.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DashboardDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: CachedDashboardEntity)

    @Query("SELECT * FROM cached_dashboard WHERE id = 0")
    suspend fun get(): CachedDashboardEntity?

    @Query("DELETE FROM cached_dashboard")
    suspend fun clear()
}

@Dao
interface BlockedAppDao {
    @Query("SELECT * FROM blocked_apps ORDER BY label COLLATE NOCASE")
    fun observe(): Flow<List<BlockedAppEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: BlockedAppEntity)

    @Query("SELECT packageName FROM blocked_apps")
    suspend fun packages(): List<String>

    @Query("DELETE FROM blocked_apps WHERE packageName = :pkg")
    suspend fun remove(pkg: String)
}

@Dao
interface TelemetryDao {
    @Insert
    suspend fun enqueue(entity: TelemetryBatchEntity)

    @Query("SELECT * FROM telemetry_queue ORDER BY id LIMIT 48")
    suspend fun pending(): List<TelemetryBatchEntity>

    @Query("DELETE FROM telemetry_queue WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM telemetry_queue WHERE createdAt < :before")
    suspend fun prune(before: Long)
}

@Dao
interface UnlockLogDao {
    @Insert
    suspend fun insert(entity: UnlockLogEntity)

    @Query("SELECT * FROM unlock_logs ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<UnlockLogEntity>>

    @Query("SELECT * FROM unlock_logs WHERE synced = 0 ORDER BY id LIMIT 100")
    suspend fun unsynced(): List<UnlockLogEntity>

    @Query("UPDATE unlock_logs SET synced = 1 WHERE id IN (:ids)")
    suspend fun markSynced(ids: List<Long>)
}

@Dao
interface CoachReportDao {
    @Query("SELECT * FROM coach_reports ORDER BY createdAt DESC LIMIT 40")
    fun observe(): Flow<List<CoachReportEntity>>

    @Query("SELECT * FROM coach_reports WHERE id = :id")
    suspend fun get(id: String): CoachReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: CoachReportEntity)

    @Query("DELETE FROM coach_reports")
    suspend fun clear()
}
