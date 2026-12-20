package com.personalaios.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.personalaios.app.data.local.BlockedAppEntity
import com.personalaios.app.data.remote.ApiFactory
import com.personalaios.app.data.remote.AiKey
import com.personalaios.app.data.remote.ApiKeyRequest
import com.personalaios.app.data.remote.NotConfiguredException
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.di.AppContainer
import com.personalaios.app.telemetry.UsageCollector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

/** One ViewModel for the four tabs: they all read the same offline-first store. */
class OsViewModel(private val c: AppContainer) : ViewModel() {
    val dashboard = c.store.dashboard
    val stale = c.store.stale
    val demo = c.prefs.demoMode
    val maskedKey = c.prefs.maskedKey
    val engine = c.engine
    val profile = c.profile

    val reports = c.store.reports.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val blockedApps = c.db.blockedAppDao().observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val shieldEnabled = c.prefs.shieldEnabled

    /** Key of the action in flight (disables its button), or null. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy = _busy.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    val savedBaseUrl: String get() = c.secure.baseUrl
    val hasToken: Boolean get() = c.secure.hasToken
    val fastModelId: String get() = c.prefs.fastModelId
    val strategicModelId: String get() = c.prefs.strategicModelId

    init {
        viewModelScope.launch {
            c.store.loadCache()
            c.store.refresh()
        }
    }

    private fun say(text: String) {
        _messages.tryEmit(text)
    }

    private fun describe(e: Throwable): String = when (e) {
        is NotConfiguredException -> "Add your server address in AI & Server Setup first."
        is HttpException -> when (e.code()) {
            401, 403 -> "Your server did not accept the access key."
            404 -> "Your server is not set up for this yet."
            else -> "Your server had a problem (code ${e.code()})."
        }
        is IOException -> "Cannot reach your server. Check the connection or the power."
        else -> "Your server sent something unexpected."
    }

    private fun run(key: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = key
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(describe(e))
            } finally {
                _busy.value = null
            }
        }
    }

    fun refresh(announce: Boolean = false) {
        viewModelScope.launch {
            val result = c.store.refresh()
            if (announce) say(result.fold({ "Up to date." }, { describe(it) }))
        }
    }

    fun launchOutreach() = run("outreach") {
        c.store.triggerOutreach().fold(
            { say(if (it.started) "Emails are on their way." else "Your server did not start the emails.") },
            { say(describe(it)) },
        )
    }

    fun replan(reason: String) = run("replan_$reason") {
        c.store.replan(reason, UsageCollector.batteryPercent(c.context)).fold(
            { say("Your plan is updated.") },
            { say(describe(it)) },
        )
    }

    fun submitProof(request: ProofSubmitRequest, onDone: () -> Unit) = run("proof") {
        c.store.submitProof(request).fold(
            {
                say(if (it.verified) it.coachNote.ifBlank { "Proof added." } else "Not accepted: ${it.coachNote.ifBlank { "try again with clearer proof." }}")
                if (it.verified) onDone()
            },
            { say(describe(it)) },
        )
    }

    fun decide(reportId: String, adjustmentId: String, accept: Boolean) = run("decide_$adjustmentId") {
        c.store.coachDecision(reportId, adjustmentId, accept).fold({ say(it) }, { say(describe(it)) })
    }

    fun setDemo(on: Boolean) {
        if (c.prefs.demoMode.value == on) return
        c.prefs.setDemoMode(on)
        viewModelScope.launch {
            c.store.onModeChanged()
            say(if (on) "Practice Mode is on." else "Practice Mode is off. Using your server.")
        }
    }

    /** A blank token keeps the one already stored. */
    fun saveConnection(url: String, token: String) = run("save_connection") {
        if (ApiFactory.normalize(url) == null) {
            say("Enter the full https:// address of your server.")
            return@run
        }
        c.secure.saveBaseUrl(url)
        if (token.isNotBlank()) c.secure.saveToken(token)
        say("Connection saved.")
    }

    fun testConnection() = run("test_connection") {
        val d = c.repos.remote.dashboard()
        say("Connected. Your server answered for ${d.date.ifBlank { "today" }}.")
    }

    fun saveApiKey(key: String, fastModel: String, strategicModel: String, onSaved: () -> Unit) = run("save_key") {
        val k = key.trim()
        if (!AiKey.isAccepted(k)) {
            say("That does not look like an OpenRouter (sk-or-v1-…) or Claude (sk-ant-…) key.")
            return@run
        }
        if (fastModel.isBlank() || strategicModel.isBlank()) {
            say("Both model names are needed.")
            return@run
        }
        val res = c.repos.current().saveApiKey(ApiKeyRequest(k, fastModel.trim(), strategicModel.trim()))
        if (res.saved) {
            c.prefs.fastModelId = fastModel
            c.prefs.strategicModelId = strategicModel
            c.prefs.setMaskedKey(res.maskedKey)
            say("Key saved: ${res.maskedKey}")
            onSaved()
        } else {
            say("That key was not accepted. Check it and try again.")
        }
    }

    fun notify(text: String) = say(text)

    /**
     * The Focus Shield switch. It cannot be turned off during focus hours: that would be a
     * one-tap way around the unlock questions.
     */
    fun setShield(on: Boolean, focusNow: Boolean, ready: Boolean) {
        when {
            on && !ready -> {
                c.prefs.setShieldEnabled(true)
                say("Finish Setup Permissions to turn Focus Shield on.")
            }
            !on && focusNow -> say("You can turn this off after this focus block.")
            else -> c.prefs.setShieldEnabled(on)
        }
    }

    fun setBlocked(pkg: String, label: String, blocked: Boolean) {
        viewModelScope.launch {
            if (blocked) c.db.blockedAppDao().put(BlockedAppEntity(pkg, label)) else c.db.blockedAppDao().remove(pkg)
        }
    }

    companion object {
        fun factory(c: AppContainer): ViewModelProvider.Factory = viewModelFactory { initializer { OsViewModel(c) } }
    }
}
