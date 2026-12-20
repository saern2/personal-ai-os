package com.personalaios.app.data.repo

import com.personalaios.app.data.prefs.AppPrefs
import com.personalaios.app.data.profile.OperatingProfile
import com.personalaios.app.data.remote.AdjustmentDto
import com.personalaios.app.data.remote.ApiKeyRequest
import com.personalaios.app.data.remote.ApiKeyResponse
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.CoachDecisionRequest
import com.personalaios.app.data.remote.CoachDecisionResponse
import com.personalaios.app.data.remote.CoachReportDto
import com.personalaios.app.data.remote.DashboardDto
import com.personalaios.app.data.remote.DriftItemDto
import com.personalaios.app.data.remote.LockMode
import com.personalaios.app.data.remote.OutreachResponse
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.data.remote.ProofSubmitResponse
import com.personalaios.app.data.remote.QuotaDto
import com.personalaios.app.data.remote.QuotaKeys
import com.personalaios.app.data.remote.QuotasDto
import com.personalaios.app.data.remote.ReplanRequest
import com.personalaios.app.data.remote.ReplanResponse
import com.personalaios.app.data.remote.SourceLinksDto
import com.personalaios.app.data.remote.TelemetrySyncRequest
import com.personalaios.app.data.remote.TelemetrySyncResponse
import com.personalaios.app.data.remote.UnlockEvaluateRequest
import com.personalaios.app.data.remote.UnlockEvaluateResponse
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.enforcer.AnswerValidator
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.delay
import java.time.LocalDate

/**
 * Local Demo/Seed Mode backend. Everything is derived from operating_profile.json via
 * [ScheduleEngine]; nothing leaves the phone. Reached only through [RepositoryProvider].
 */
class FakeRepository(
    private val profile: OperatingProfile,
    private val engine: ScheduleEngine,
    private val prefs: AppPrefs,
) : OsRepository {

    private var replanned: Pair<LocalDate, List<BlockDto>>? = null
    private val adjustmentStatus = HashMap<String, String>()
    private val links = SourceLinksDto("https://www.notion.so", "https://docs.google.com/spreadsheets")

    private fun quotas(date: String): QuotasDto {
        val q = profile.dailyMandatoryQuotas
        return QuotasDto(
            snapLenses = QuotaDto(prefs.demoCount(date, QuotaKeys.SNAP), q.snapLenses.target),
            emailOutreach = QuotaDto(prefs.demoCount(date, QuotaKeys.EMAIL), q.emailOutreach.target),
            dmOutreach = QuotaDto(prefs.demoCount(date, QuotaKeys.DM), q.dmOutreach.targetMax),
            brandingPosts = QuotaDto(
                prefs.demoCount(date, QuotaKeys.BRANDING),
                q.personalBranding.target * q.personalBranding.platforms.size.coerceAtLeast(1),
            ),
        )
    }

    private fun roadmap(date: LocalDate): List<BlockDto> =
        replanned?.takeIf { it.first == date }?.second ?: engine.blocks(date)

    private fun alignment(q: QuotasDto): Int {
        val parts = QuotaKeys.all.mapNotNull { q.byKey(it) }.filter { it.target > 0 }
        if (parts.isEmpty()) return 0
        return (parts.sumOf { (it.done.toDouble() / it.target).coerceAtMost(1.0) } / parts.size * 100).toInt()
    }

    override suspend fun dashboard(): DashboardDto {
        val now = Pkt.now()
        val date = now.toLocalDate()
        val q = quotas(date.toString())
        val blocks = roadmap(date)
        val active = ScheduleEngine.activeAt(blocks, now.toLocalTime()) ?: ScheduleEngine.nextAfter(blocks, now.toLocalTime())
        return DashboardDto(
            date = date.toString(),
            dayType = engine.dayType(date),
            alignmentScore = alignment(q),
            powerState = engine.powerState(now),
            quotas = q,
            activeBlock = active,
            roadmap = blocks,
            sourceLinks = links,
            coachReports = seedReports(date, q),
        )
    }

    private fun adj(id: String, text: String) = AdjustmentDto(id, text, adjustmentStatus[id] ?: "PENDING")

    private fun seedReports(date: LocalDate, q: QuotasDto): List<CoachReportDto> = listOf(
        CoachReportDto(
            id = "practice-morning-$date", type = "MORNING_STRATEGY", title = "Morning Plan",
            createdPkt = "$date 04:30", alignmentScore = alignment(q),
            summary = "Lenses before Fajr, emails on one tap, DMs after Isha. Protect the 05:00 sprint: it carries the day.",
            frameworkInsight = "Eat the frog: the hardest quota goes first, while willpower and power supply are both full.",
            frameworkSource = "Sample playbook card",
            adjustments = listOf(adj("practice-adj-1", "Move phone charging to 15:45 so the Pixel is full before the 17:45 blackout.")),
            fullUrl = links.notionUrl,
        ),
        CoachReportDto(
            id = "practice-review-${date.minusDays(1)}", type = "EVENING_AUDIT", title = "Evening Review",
            createdPkt = "${date.minusDays(1)} 23:15", alignmentScore = 62,
            summary = "Sample review. 47 minutes went to short-video apps between Maghrib and Isha, right where the branding post was planned.",
            driftBreakdown = listOf(DriftItemDto("Instagram", 27), DriftItemDto("YouTube", 14), DriftItemDto("TikTok", 6)),
            frameworkInsight = "Implementation intention: 'When tuition ends at 18:30, I open the branding draft before anything else.'",
            frameworkSource = "Sample playbook card",
            adjustments = listOf(
                adj("practice-adj-2", "Block social apps 18:30-19:20 until the branding post is done."),
                adj("practice-adj-3", "Shorten the evening pause pass from 10 to 5 minutes."),
            ),
            fullUrl = links.sheetUrl,
        ),
        CoachReportDto(
            id = "practice-weekly", type = "WEEKLY_CEO", title = "Weekly Review",
            createdPkt = "Sample", alignmentScore = 71,
            summary = "Sample review. Mon-Thu revenue quotas held on 3 of 4 days. Weekend deep tracks stayed inside Fri-Sun.",
            frameworkInsight = "Keep the main thing the main thing: lenses and outreach fund everything else.",
            frameworkSource = "Sample playbook card",
            fullUrl = links.notionUrl,
        ),
    )

    override suspend fun syncTelemetry(request: TelemetrySyncRequest) = TelemetrySyncResponse(status = "ok")

    override suspend fun evaluateUnlock(request: UnlockEvaluateRequest): UnlockEvaluateResponse {
        delay(900)
        val a = request.answers
        val task = a.getOrNull(0).orEmpty()
        val category = a.getOrNull(1).orEmpty().take(1).uppercase()
        val minutes = a.getOrNull(3).orEmpty().takeWhile { it.isDigit() }.toIntOrNull() ?: 3
        val honest = a.getOrNull(4).orEmpty().startsWith("DEFEND", ignoreCase = true)
        val vague = AnswerValidator.taskError(task) != null
        val lagging = request.remainingQuotas.maxByOrNull { it.value }
        val blockTitle = request.activeBlock?.title ?: "your current block"
        return if (category == "C" || !honest || vague) {
            UnlockEvaluateResponse(
                decision = "CHALLENGE",
                approvedMinutes = 0,
                coachFeedback = "This is a craving, not a task. You are in \"$blockTitle\"" +
                    (lagging?.takeIf { it.value > 0 }?.let { " with ${it.value} ${QuotaKeys.label(it.key)} still open" } ?: "") +
                    ". ${request.appName} will still be there when the block ends.",
                rationalizationDetected = true,
            )
        } else {
            UnlockEvaluateResponse(
                decision = "APPROVE",
                approvedMinutes = minutes.coerceIn(3, 10),
                coachFeedback = "Specific and defensible. Do exactly that one thing, hit your stop signal, come back.",
                rationalizationDetected = false,
            )
        }
    }

    override suspend fun submitProof(request: ProofSubmitRequest): ProofSubmitResponse {
        delay(500)
        val date = Pkt.today().toString()
        var updated: QuotaDto? = null
        if (request.quotaKey in QuotaKeys.all && request.incrementBy > 0) {
            val current = quotas(date).byKey(request.quotaKey) ?: QuotaDto()
            val done = (current.done + request.incrementBy).coerceAtMost(current.target * 2)
            prefs.setDemoCount(date, request.quotaKey, done)
            updated = QuotaDto(done, current.target)
        }
        return ProofSubmitResponse(
            verified = true,
            updatedQuota = updated,
            coachNote = if (updated != null && updated.done >= updated.target) "Quota closed. Next block." else "Logged. Keep the streak moving.",
            unlockGranted = false,
            recordUrl = links.sheetUrl,
        )
    }

    override suspend fun triggerOutreach(): OutreachResponse {
        delay(700)
        val date = Pkt.today().toString()
        prefs.setDemoCount(date, QuotaKeys.EMAIL, profile.dailyMandatoryQuotas.emailOutreach.target)
        return OutreachResponse(started = true, runId = "practice-run-${System.currentTimeMillis() % 100000}", trackingUrl = links.sheetUrl)
    }

    override suspend fun replan(request: ReplanRequest): ReplanResponse {
        delay(800)
        val now = Pkt.now()
        val date = now.toLocalDate()
        val time = now.toLocalTime()
        var blocks = roadmap(date)
        when (request.triggerReason) {
            "power_low" -> blocks = blocks.map { b ->
                val upcoming = b.window()?.end?.isAfter(time) == true
                if (upcoming && b.id.endsWith("snap-create")) {
                    b.copy(
                        title = "Phone-only: DM follow-ups + lens captions",
                        nextAction = "Laptop is low. Write tomorrow's lens captions and send DM follow-ups from the phone.",
                        proofRequired = "Count log of DMs sent", quotaKey = QuotaKeys.DM,
                    )
                } else {
                    b
                }
            }
            "uni_free_gap" -> {
                val end = time.plusMinutes(60)
                if (end.isAfter(time)) {
                    blocks = (blocks.filterNot { it.id.endsWith("free-gap") } + BlockDto(
                        id = "$date-free-gap", title = "Free-gap DM sprint", anchor = "Campus",
                        startPkt = Pkt.format(time), endPkt = Pkt.format(end), lockMode = LockMode.HARD,
                        proofRequired = "Count log of DMs sent",
                        nextAction = "One hour, phone only: send 8 personalized DMs.", quotaKey = QuotaKeys.DM,
                    )).sortedBy { it.window()?.start }
                }
            }
            "missed_block" -> blocks = blocks.map { b ->
                if (b.id.endsWith("dm-sprint")) b.copy(nextAction = "Missed block recovered here: DMs first, then the missed item for 20 minutes.") else b
            }
        }
        replanned = date to blocks
        val active = ScheduleEngine.activeAt(blocks, time) ?: ScheduleEngine.nextAfter(blocks, time)
        return ReplanResponse(activeBlock = active, roadmap = blocks, sourceLinks = links)
    }

    override suspend fun saveApiKey(request: ApiKeyRequest): ApiKeyResponse {
        delay(400)
        val key = request.claudeApiKey.trim()
        val ok = key.startsWith("sk-ant-") && key.length >= 20
        return ApiKeyResponse(saved = ok, maskedKey = if (ok) "sk-ant-…${key.takeLast(4)}" else "")
    }

    override suspend fun coachDecision(request: CoachDecisionRequest): CoachDecisionResponse {
        delay(300)
        adjustmentStatus[request.adjustmentId] = if (request.action == "ACCEPT") "ACCEPTED" else "REJECTED"
        return CoachDecisionResponse(status = "ok", message = if (request.action == "ACCEPT") "Rule applies from tomorrow." else "Dismissed.")
    }
}
