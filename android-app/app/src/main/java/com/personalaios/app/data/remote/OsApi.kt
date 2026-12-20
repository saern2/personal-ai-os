package com.personalaios.app.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

/** The 8 strict APK <-> n8n contracts from CLAUDE.md Section 6. Bearer auth is added by [AuthInterceptor]. */
interface OsApi {
    @GET("webhook/os/dashboard/today")
    suspend fun dashboardToday(): DashboardDto

    @POST("webhook/os/telemetry/sync")
    suspend fun telemetrySync(@Body body: TelemetrySyncRequest): TelemetrySyncResponse

    @POST("webhook/os/unlock/evaluate")
    suspend fun unlockEvaluate(@Body body: UnlockEvaluateRequest): UnlockEvaluateResponse

    @POST("webhook/os/proof/submit")
    suspend fun proofSubmit(@Body body: ProofSubmitRequest): ProofSubmitResponse

    @POST("webhook/os/trigger/outreach")
    suspend fun triggerOutreach(): OutreachResponse

    @POST("webhook/os/replan/live")
    suspend fun replanLive(@Body body: ReplanRequest): ReplanResponse

    @PUT("webhook/os/settings/api-key")
    suspend fun saveApiKey(@Body body: ApiKeyRequest): ApiKeyResponse

    @POST("webhook/os/coach/decision")
    suspend fun coachDecision(@Body body: CoachDecisionRequest): CoachDecisionResponse
}
