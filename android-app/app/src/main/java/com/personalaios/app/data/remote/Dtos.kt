package com.personalaios.app.data.remote

import com.personalaios.app.util.Pkt
import com.personalaios.app.util.TimeWindow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

/** Shared Json: camelCase Kotlin properties <-> snake_case wire keys (CLAUDE.md Section 6). */
val OsJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
    namingStrategy = JsonNamingStrategy.SnakeCase
}

object LockMode {
    const val HARD = "HARD"
    const val SOFT = "SOFT"
    const val NONE = "NONE"
}

// ---- 1. GET /webhook/os/dashboard/today ----

@Serializable
data class DashboardDto(
    val date: String = "",
    val dayType: String = "",
    val alignmentScore: Int = 0,
    val powerState: PowerStateDto = PowerStateDto(),
    val quotas: QuotasDto = QuotasDto(),
    val activeBlock: BlockDto? = null,
    val roadmap: List<BlockDto> = emptyList(),
    val sourceLinks: SourceLinksDto = SourceLinksDto(),
    /** Optional extension: structured coach cards for Tab 3. */
    val coachReports: List<CoachReportDto> = emptyList(),
)

@Serializable
data class PowerStateDto(
    val status: String = "",
    val nextChangePkt: String = "",
    val alert: String? = null,
)

@Serializable
data class QuotaDto(val done: Int = 0, val target: Int = 0)

@Serializable
data class QuotasDto(
    val snapLenses: QuotaDto = QuotaDto(0, 20),
    val emailOutreach: QuotaDto = QuotaDto(0, 60),
    val dmOutreach: QuotaDto = QuotaDto(0, 20),
    val brandingPosts: QuotaDto = QuotaDto(0, 4),
) {
    fun byKey(key: String?): QuotaDto? = when (key) {
        QuotaKeys.SNAP -> snapLenses
        QuotaKeys.EMAIL -> emailOutreach
        QuotaKeys.DM -> dmOutreach
        QuotaKeys.BRANDING -> brandingPosts
        else -> null
    }

    fun withKey(key: String, value: QuotaDto): QuotasDto = when (key) {
        QuotaKeys.SNAP -> copy(snapLenses = value)
        QuotaKeys.EMAIL -> copy(emailOutreach = value)
        QuotaKeys.DM -> copy(dmOutreach = value)
        QuotaKeys.BRANDING -> copy(brandingPosts = value)
        else -> this
    }

    fun remaining(): Map<String, Int> = QuotaKeys.all.associateWith { k ->
        val q = byKey(k) ?: QuotaDto()
        (q.target - q.done).coerceAtLeast(0)
    }
}

object QuotaKeys {
    const val SNAP = "snap_lenses"
    const val EMAIL = "email_outreach"
    const val DM = "dm_outreach"
    const val BRANDING = "branding_posts"
    val all = listOf(SNAP, EMAIL, DM, BRANDING)

    fun label(key: String?): String = when (key) {
        SNAP -> "Snap"
        EMAIL -> "Emails"
        DM -> "DMs"
        BRANDING -> "Posts"
        "mvp" -> "MVP Build"
        "ai_course" -> "Agentic AI Course"
        else -> "General"
    }
}

@Serializable
data class BlockDto(
    val id: String = "",
    val title: String = "",
    val anchor: String = "",
    val startPkt: String = "",
    val endPkt: String = "",
    val lockMode: String = LockMode.NONE,
    val proofRequired: String = "",
    val nextAction: String = "",
    val quotaKey: String? = null,
) {
    fun window(): TimeWindow? {
        val s = Pkt.parse(startPkt) ?: return null
        val e = Pkt.parse(endPkt) ?: return null
        return TimeWindow(s, e)
    }

    val isHard: Boolean get() = lockMode.equals(LockMode.HARD, ignoreCase = true)
    val isSoft: Boolean get() = lockMode.equals(LockMode.SOFT, ignoreCase = true)
}

@Serializable
data class SourceLinksDto(val notionUrl: String = "", val sheetUrl: String = "")

@Serializable
data class CoachReportDto(
    val id: String = "",
    /** MORNING_STRATEGY | LIVE_RECALIBRATION | EVENING_AUDIT | WEEKLY_CEO */
    val type: String = "",
    val title: String = "",
    val createdPkt: String = "",
    val alignmentScore: Int = 0,
    val summary: String = "",
    val driftBreakdown: List<DriftItemDto> = emptyList(),
    val frameworkInsight: String = "",
    val frameworkSource: String = "",
    val adjustments: List<AdjustmentDto> = emptyList(),
    val fullUrl: String = "",
)

@Serializable
data class DriftItemDto(val appName: String = "", val minutes: Int = 0)

@Serializable
data class AdjustmentDto(
    val id: String = "",
    val text: String = "",
    /** PENDING | ACCEPTED | REJECTED */
    val status: String = "PENDING",
)

// ---- 2. POST /webhook/os/telemetry/sync ----

@Serializable
data class TelemetrySyncRequest(
    val windowStartPkt: String = "",
    val windowEndPkt: String = "",
    val batteryPercent: Int = -1,
    val unlockCount: Int = 0,
    val apps: List<AppUsageDto> = emptyList(),
    /** Emergency-unlock decisions made offline or forced, queued for the evening audit. */
    val unlockLogs: List<UnlockLogDto> = emptyList(),
    /** Packages the user chose to block, so the server counts distraction minutes against the same list. */
    val blockedPackages: List<String> = emptyList(),
)

@Serializable
data class AppUsageDto(
    val appPackage: String = "",
    val appName: String = "",
    val foregroundSeconds: Long = 0,
    val launchCount: Int = 0,
)

@Serializable
data class UnlockLogDto(
    val atPkt: String = "",
    val appPackage: String = "",
    val appName: String = "",
    val blockId: String = "",
    val answers: List<String> = emptyList(),
    val decision: String = "",
    val approvedMinutes: Int = 0,
    val mode: String = "",
)

@Serializable
data class TelemetrySyncResponse(val status: String = "", val driftAlert: DriftAlertDto? = null)

@Serializable
data class DriftAlertDto(val message: String = "", val suggestedAction: String = "")

// ---- 3. POST /webhook/os/unlock/evaluate ----

@Serializable
data class UnlockEvaluateRequest(
    val appPackage: String,
    val appName: String,
    val activeBlock: BlockDto? = null,
    val remainingQuotas: Map<String, Int> = emptyMap(),
    val answers: List<String> = emptyList(),
)

@Serializable
data class UnlockEvaluateResponse(
    val decision: String = "CHALLENGE",
    val approvedMinutes: Int = 0,
    val coachFeedback: String = "",
    val rationalizationDetected: Boolean = false,
)

// ---- 4. POST /webhook/os/proof/submit ----

@Serializable
data class ProofSubmitRequest(
    val blockId: String = "",
    val quotaKey: String = "",
    val incrementBy: Int = 0,
    val note: String = "",
    val imageBase64Optional: String? = null,
)

@Serializable
data class ProofSubmitResponse(
    val verified: Boolean = false,
    val updatedQuota: QuotaDto? = null,
    val coachNote: String = "",
    val unlockGranted: Boolean = false,
    val recordUrl: String? = null,
)

// ---- 5. POST /webhook/os/trigger/outreach ----

@Serializable
data class OutreachResponse(val started: Boolean = false, val runId: String = "", val trackingUrl: String = "")

// ---- 6. POST /webhook/os/replan/live ----

@Serializable
data class ReplanRequest(val triggerReason: String, val currentTimePkt: String, val batteryPercent: Int)

@Serializable
data class ReplanResponse(
    val activeBlock: BlockDto? = null,
    val roadmap: List<BlockDto> = emptyList(),
    val sourceLinks: SourceLinksDto? = null,
)

// ---- 7. PUT /webhook/os/settings/api-key ----

@Serializable
data class ApiKeyRequest(val claudeApiKey: String, val fastModelId: String, val strategicModelId: String)

@Serializable
data class ApiKeyResponse(val saved: Boolean = false, val maskedKey: String = "")

// ---- 8. POST /webhook/os/coach/decision ----

@Serializable
data class CoachDecisionRequest(val reportId: String, val adjustmentId: String, val action: String)

@Serializable
data class CoachDecisionResponse(
    val status: String = "",
    /** Updated lock/schedule rules; when present they replace today's roadmap. */
    val roadmap: List<BlockDto> = emptyList(),
    val message: String = "",
)
