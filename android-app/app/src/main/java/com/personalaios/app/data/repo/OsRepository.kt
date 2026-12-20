package com.personalaios.app.data.repo

import com.personalaios.app.data.prefs.AppPrefs
import com.personalaios.app.data.remote.ApiFactory
import com.personalaios.app.data.remote.ApiKeyRequest
import com.personalaios.app.data.remote.ApiKeyResponse
import com.personalaios.app.data.remote.CoachDecisionRequest
import com.personalaios.app.data.remote.CoachDecisionResponse
import com.personalaios.app.data.remote.DashboardDto
import com.personalaios.app.data.remote.OutreachResponse
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.data.remote.ProofSubmitResponse
import com.personalaios.app.data.remote.ReplanRequest
import com.personalaios.app.data.remote.ReplanResponse
import com.personalaios.app.data.remote.TelemetrySyncRequest
import com.personalaios.app.data.remote.TelemetrySyncResponse
import com.personalaios.app.data.remote.UnlockEvaluateRequest
import com.personalaios.app.data.remote.UnlockEvaluateResponse

/** One method per Section 6 endpoint. Implemented by [RemoteRepository] (n8n) and [FakeRepository] (Demo Mode). */
interface OsRepository {
    suspend fun dashboard(): DashboardDto
    suspend fun syncTelemetry(request: TelemetrySyncRequest): TelemetrySyncResponse
    suspend fun evaluateUnlock(request: UnlockEvaluateRequest): UnlockEvaluateResponse
    suspend fun submitProof(request: ProofSubmitRequest): ProofSubmitResponse
    suspend fun triggerOutreach(): OutreachResponse
    suspend fun replan(request: ReplanRequest): ReplanResponse
    suspend fun saveApiKey(request: ApiKeyRequest): ApiKeyResponse
    suspend fun coachDecision(request: CoachDecisionRequest): CoachDecisionResponse
}

class RemoteRepository(private val factory: ApiFactory) : OsRepository {
    override suspend fun dashboard() = factory.api().dashboardToday()
    override suspend fun syncTelemetry(request: TelemetrySyncRequest) = factory.api().telemetrySync(request)
    override suspend fun evaluateUnlock(request: UnlockEvaluateRequest) = factory.api().unlockEvaluate(request)
    override suspend fun submitProof(request: ProofSubmitRequest) = factory.api().proofSubmit(request)
    override suspend fun triggerOutreach() = factory.api().triggerOutreach()
    override suspend fun replan(request: ReplanRequest) = factory.api().replanLive(request)
    override suspend fun saveApiKey(request: ApiKeyRequest) = factory.api().saveApiKey(request)
    override suspend fun coachDecision(request: CoachDecisionRequest) = factory.api().coachDecision(request)
}

/** The only place that chooses between the fake and the real backend: the Demo Mode toggle. */
class RepositoryProvider(
    private val prefs: AppPrefs,
    val remote: RemoteRepository,
    private val fake: FakeRepository,
) {
    val isDemo: Boolean get() = prefs.demoMode.value
    fun current(): OsRepository = if (isDemo) fake else remote
}
