package com.personalaios.app.enforcer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personalaios.app.data.local.UnlockLogEntity
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.OsJson
import com.personalaios.app.data.remote.QuotaKeys
import com.personalaios.app.data.remote.UnlockEvaluateRequest
import com.personalaios.app.di.AppContainer
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** State machine for one run of the 5-Question Emergency Unlock Gate. */
class GateController(
    private val c: AppContainer,
    parent: CoroutineScope,
    val appPackage: String,
    val appName: String,
    val block: BlockDto?,
    val isTest: Boolean,
    private val onGrantPass: (minutes: Int) -> Unit,
    private val onStayLocked: () -> Unit,
) {
    enum class Phase { FORM, EVALUATING, APPROVED, CHALLENGED, OFFLINE_WAIT, OFFLINE_READY }

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job) + Dispatchers.Main.immediate)

    var phase by mutableStateOf(Phase.FORM)
        private set
    var answers by mutableStateOf(GateAnswers())
    var errors by mutableStateOf<List<String>>(emptyList())
        private set
    var reflectionLeft by mutableIntStateOf(c.profile.antiDistractionRules.emergencyMinReflectionSeconds.coerceAtLeast(0))
        private set
    var offlineLeft by mutableIntStateOf(c.profile.antiDistractionRules.offlineFailsafeCountdownSeconds.coerceAtLeast(0))
        private set
    var feedback by mutableStateOf("")
        private set
    var approvedMinutes by mutableIntStateOf(0)
        private set

    /** Minutes left in the active block, for Q3. */
    val blockEndPkt: String = block?.endPkt?.takeIf { it.isNotBlank() } ?: "the block ends"

    fun minutesLeftInBlock(): Long? = block?.window()?.end?.let { Pkt.minutesUntil(it, Pkt.now().toLocalTime()) }

    /** The most-behind quota, e.g. "Snap Lenses 6/20", for Q3. */
    val laggingQuota: String? = c.store.dashboard.value?.quotas?.let { q ->
        QuotaKeys.all.mapNotNull { k -> q.byKey(k)?.let { k to it } }
            .filter { it.second.target > it.second.done }
            .maxByOrNull { (it.second.target - it.second.done).toDouble() / it.second.target }
            ?.let { "${QuotaKeys.label(it.first)} ${it.second.done}/${it.second.target}" }
    }

    init {
        scope.launch {
            while (reflectionLeft > 0) {
                delay(1000)
                reflectionLeft -= 1
            }
        }
    }

    val canSubmit: Boolean get() = phase == Phase.FORM && reflectionLeft <= 0

    /** Current question, 0-based, in the one-at-a-time flow. */
    var step by mutableIntStateOf(0)
        private set
    val isLastStep: Boolean get() = step == AnswerValidator.STEPS - 1

    /** Validates only the current question, then moves on (or sends on the last one). */
    fun next() {
        if (phase != Phase.FORM) return
        errors = AnswerValidator.stepErrors(step, answers)
        if (errors.isNotEmpty()) return
        if (isLastStep) submit() else step += 1
    }

    fun back() {
        if (phase != Phase.FORM || step == 0) return
        errors = emptyList()
        step -= 1
    }

    fun submit() {
        if (!canSubmit) return
        errors = AnswerValidator.validate(answers)
        if (errors.isNotEmpty()) return
        phase = Phase.EVALUATING
        val request = UnlockEvaluateRequest(
            appPackage = appPackage,
            appName = appName,
            activeBlock = block,
            remainingQuotas = c.store.dashboard.value?.quotas?.remaining().orEmpty(),
            answers = answers.toWire(),
        )
        scope.launch {
            val response = try {
                withTimeout(20_000) { c.repos.current().evaluateUnlock(request) }
            } catch (e: CancellationException) {
                if (!scope.coroutineContext.job.isActive) throw e
                null // timed out: treat the VPS as unreachable
            } catch (e: Exception) {
                null
            }
            if (response == null) {
                startOfflineFailsafe()
                return@launch
            }
            feedback = response.coachFeedback
            if (response.decision.equals("APPROVE", ignoreCase = true)) {
                val asked = answers.minutes ?: 3
                approvedMinutes = (if (response.approvedMinutes > 0) response.approvedMinutes else asked).coerceIn(1, 10)
                phase = Phase.APPROVED
                log("APPROVE", approvedMinutes, "ONLINE", synced = true)
            } else {
                phase = Phase.CHALLENGED
                log("CHALLENGE", 0, "ONLINE", synced = true)
            }
        }
    }

    /** VPS unreachable: same 5 answers, then a mandatory silent countdown before any pass. */
    private suspend fun startOfflineFailsafe() {
        phase = Phase.OFFLINE_WAIT
        while (offlineLeft > 0) {
            delay(1000)
            offlineLeft -= 1
        }
        approvedMinutes = answers.minutes ?: 3
        phase = Phase.OFFLINE_READY
    }

    fun startApprovedPass() {
        if (phase == Phase.OFFLINE_READY) log("OFFLINE_PASS", approvedMinutes, "OFFLINE", synced = false)
        finishWithPass(approvedMinutes)
    }

    fun forceBreach() {
        log("BREACH", BREACH_MINUTES, if (phase == Phase.CHALLENGED) "ONLINE" else "OFFLINE", synced = false)
        finishWithPass(BREACH_MINUTES)
    }

    fun stayLocked() {
        if (phase != Phase.FORM) log("STAYED_LOCKED", 0, "ONLINE", synced = false)
        close()
        onStayLocked()
    }

    private fun finishWithPass(minutes: Int) {
        close()
        onGrantPass(minutes)
    }

    fun close() {
        scope.cancel()
    }

    private fun log(decision: String, minutes: Int, mode: String, synced: Boolean) {
        if (isTest) return
        val now = Pkt.now()
        val entity = UnlockLogEntity(
            atMillis = System.currentTimeMillis(),
            atPkt = "${now.toLocalDate()} ${Pkt.format(now.toLocalTime())}",
            appPackage = appPackage,
            appName = appName,
            blockId = block?.id.orEmpty(),
            answersJson = OsJson.encodeToString(ListSerializer(String.serializer()), answers.toWire()),
            decision = decision,
            approvedMinutes = minutes,
            mode = mode,
            synced = synced || c.repos.isDemo,
        )
        // App scope: the write must survive the gate closing right after.
        c.appScope.launch { runCatching { c.db.unlockLogDao().insert(entity) } }
    }

    companion object {
        const val BREACH_MINUTES = 5
    }
}
