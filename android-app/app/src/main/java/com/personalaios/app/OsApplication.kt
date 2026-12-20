package com.personalaios.app

import android.app.Application
import com.personalaios.app.di.AppContainer
import com.personalaios.app.enforcer.Notifications
import com.personalaios.app.enforcer.PowerAlertScheduler
import com.personalaios.app.telemetry.TelemetrySyncWorker

class OsApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        PowerAlertScheduler.scheduleAll(this, container.profile)
        runCatching { TelemetrySyncWorker.schedule(this) }
    }
}
