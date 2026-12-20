package com.personalaios.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedDashboardEntity::class,
        BlockedAppEntity::class,
        TelemetryBatchEntity::class,
        UnlockLogEntity::class,
        CoachReportEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OsDatabase : RoomDatabase() {
    abstract fun dashboardDao(): DashboardDao
    abstract fun blockedAppDao(): BlockedAppDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun unlockLogDao(): UnlockLogDao
    abstract fun coachReportDao(): CoachReportDao

    companion object {
        fun create(context: Context): OsDatabase =
            Room.databaseBuilder(context.applicationContext, OsDatabase::class.java, "focus_os.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
