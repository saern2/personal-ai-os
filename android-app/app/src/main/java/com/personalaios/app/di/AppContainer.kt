package com.personalaios.app.di

import android.content.Context
import com.personalaios.app.data.local.OsDatabase
import com.personalaios.app.data.prefs.AppPrefs
import com.personalaios.app.data.prefs.SecureSettings
import com.personalaios.app.data.profile.OperatingProfile
import com.personalaios.app.data.profile.ProfileLoader
import com.personalaios.app.data.remote.ApiFactory
import com.personalaios.app.data.repo.FakeRepository
import com.personalaios.app.data.repo.OsStore
import com.personalaios.app.data.repo.RemoteRepository
import com.personalaios.app.data.repo.RepositoryProvider
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.enforcer.PassManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container (one per process). */
class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val profile: OperatingProfile = ProfileLoader.load(context)
    val engine = ScheduleEngine(profile)
    val prefs = AppPrefs(context)
    val secure = SecureSettings(context)
    val db: OsDatabase = OsDatabase.create(context)
    val apiFactory = ApiFactory(secure)
    val repos = RepositoryProvider(prefs, RemoteRepository(apiFactory), FakeRepository(profile, engine, prefs))
    val store = OsStore(repos, db, engine)
    val passes = PassManager()
}
