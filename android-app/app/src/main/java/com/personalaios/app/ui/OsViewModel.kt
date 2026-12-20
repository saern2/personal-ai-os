package com.personalaios.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.personalaios.app.data.local.BlockedAppEntity
import com.personalaios.app.data.remote.ApiFactory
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
    val unlockLogs = c.db.unlockLogDao().observeRecent(10).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
        is NotConfiguredException -> e.message ?: "n8n is not configured."
        is HttpException -> when (e.code()) {
            401, 403 -> "n8n rejected the bearer token (HTTP ${e.code()})."
            404 -> "n8n has no such webhook yet (HTTP 404)."
            else -> "n8n answered HTTP ${e.code()}."
        }
        is IOException -> "Cannot reach n8n. Check the connection or the power."
        else -> "Unexpected reply from n8n (${e.javaClass.simpleName})."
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
            { say(if (it.started) "Outreach started · run ${it.runId}" else "n8n did not start the outreach run.") },
            { say(describe(it)) },
        )
    }

    fun replan(reason: String) = run("replan_$reason") {
        c.store.replan(reason, UsageCollector.batteryPercent(c.context)).fold(
            { say("Roadmap recalculated.") },
            { say(describe(it)) },
        )
    }

    fun submitProof(request: ProofSubmitRequest, onDone: () -> Unit) = run("proof") {
        c.store.submitProof(request).fold(
            {
                say(if (it.verified) it.coachNote.ifBlank { "Proof verified." } else "Not verified: ${it.coachNote.ifBlank { "try again with clearer proof." }}")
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
            say(if (on) "Demo Mode on: data comes from the bundled profile." else "Demo Mode off: data comes from n8n.")
        }
    }

    /** A blank token keeps the one already stored. */
    fun saveConnection(url: String, token: String) = run("save_connection") {
        if (ApiFactory.normalize(url) == null) {
            say("Enter the full HTTPS address of your n8n, e.g. https://n8n.example.com")
            return@run
        }
        c.secure.saveBaseUrl(url)
        if (token.isNotBlank()) c.secure.saveToken(token)
        say("Connection saved.")
    }

    fun testConnection() = run("test_connection") {
        val d = c.repos.remote.dashboard()
        say("Connected. n8n returned the dashboard for ${d.date.ifBlank { "today" }}.")
    }

    fun saveApiKey(key: String, fastModel: String, strategicModel: String, onSaved: () -> Unit) = run("save_key") {
        val k = key.trim()
        if (!k.startsWith("sk-ant-")) {
            say("That does not look like a Claude API key (sk-ant-…).")
            return@run
        }
        if (fastModel.isBlank() || strategicModel.isBlank()) {
            say("Both model IDs are required.")
            return@run
        }
        val res = c.repos.current().saveApiKey(ApiKeyRequest(k, fastModel.trim(), strategicModel.trim()))
        if (res.saved) {
            c.prefs.fastModelId = fastModel
            c.prefs.strategicModelId = strategicModel
            c.prefs.setMaskedKey(res.maskedKey)
            say("Key saved on n8n: ${res.maskedKey}")
            onSaved()
        } else {
            say("n8n could not validate that key with Anthropic.")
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
