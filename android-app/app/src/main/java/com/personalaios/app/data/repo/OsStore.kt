package com.personalaios.app.data.repo

import com.personalaios.app.data.local.CachedDashboardEntity
import com.personalaios.app.data.local.CoachReportEntity
import com.personalaios.app.data.local.OsDatabase
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.CoachDecisionRequest
import com.personalaios.app.data.remote.CoachReportDto
import com.personalaios.app.data.remote.DashboardDto
import com.personalaios.app.data.remote.OsJson
import com.personalaios.app.data.remote.OutreachResponse
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.data.remote.ProofSubmitResponse
import com.personalaios.app.data.remote.ReplanRequest
import com.personalaios.app.data.schedule.ScheduleEngine
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/**
 * Offline-first state holder shared by the UI and the enforcer. Serves the Room cache, refreshes
 * from the current repository, and falls back to [ScheduleEngine] for lock rules.
 */
class OsStore(
    private val repos: RepositoryProvider,
    private val db: OsDatabase,
    private val engine: ScheduleEngine,
) {
    private val _dashboard = MutableStateFlow<DashboardDto?>(null)
    val dashboard: StateFlow<DashboardDto?> = _dashboard.asStateFlow()

    /** True when the last refresh failed and the UI is showing cached or locally computed data. */
    private val _stale = MutableStateFlow(false)
    val stale: StateFlow<Boolean> = _stale.asStateFlow()

    val reports: Flow<List<CoachReportDto>> = db.coachReportDao().observe().map { rows ->
        rows.mapNotNull { runCatching { OsJson.decodeFromString(CoachReportDto.serializer(), it.json) }.getOrNull() }
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun loadCache() {
        if (repos.isDemo || _dashboard.value != null) return
        val cached = db.dashboardDao().get() ?: return
        runCatching { OsJson.decodeFromString(DashboardDto.serializer(), cached.json) }
            .onSuccess { _dashboard.value = it; _stale.value = true }
    }

    suspend fun refresh(): Result<Unit> = attempt {
        val demo = repos.isDemo
        val d = repos.current().dashboard()
        if (demo != repos.isDemo) return@attempt
        setDashboard(d, cache = !demo)
        d.coachReports.forEach { saveReport(it) }
        _stale.value = false
    }.onFailure { _stale.value = true }

    private suspend fun setDashboard(d: DashboardDto, cache: Boolean) {
        _dashboard.value = d
        if (cache) {
            db.dashboardDao().put(CachedDashboardEntity(0, OsJson.encodeToString(DashboardDto.serializer(), d), System.currentTimeMillis()))
        }
    }

    private suspend fun saveReport(r: CoachReportDto) {
        if (r.id.isBlank()) return
        val existing = db.coachReportDao().get(r.id)
        db.coachReportDao().put(
            CoachReportEntity(r.id, OsJson.encodeToString(CoachReportDto.serializer(), r), existing?.createdAt ?: System.currentTimeMillis()),
        )
    }

    /** Called when Demo Mode is toggled: drop everything that came from the other backend. */
    suspend fun onModeChanged() {
        _dashboard.value = null
        _stale.value = false
        db.coachReportDao().clear()
        db.dashboardDao().clear()
        refresh()
    }

    suspend fun submitProof(request: ProofSubmitRequest): Result<ProofSubmitResponse> = attempt {
        val res = repos.current().submitProof(request)
        val d = _dashboard.value
        val q = res.updatedQuota
        if (d != null && q != null) setDashboard(d.copy(quotas = d.quotas.withKey(request.quotaKey, q)), cache = !repos.isDemo)
        res
    }

    suspend fun triggerOutreach(): Result<OutreachResponse> = attempt {
        val res = repos.current().triggerOutreach()
        if (repos.isDemo) refresh()
        res
    }

    suspend fun replan(reason: String, batteryPercent: Int): Result<Unit> = attempt {
        val now = Pkt.now()
        val res = repos.current().replan(ReplanRequest(reason, Pkt.format(now.toLocalTime()), batteryPercent))
        val d = _dashboard.value ?: DashboardDto(date = now.toLocalDate().toString())
        setDashboard(
            d.copy(activeBlock = res.activeBlock, roadmap = res.roadmap.ifEmpty { d.roadmap }, sourceLinks = res.sourceLinks ?: d.sourceLinks),
            cache = !repos.isDemo,
        )
        val label = when (reason) {
            "power_low" -> "Backup low / no light"
            "uni_free_gap" -> "1-hour university free gap"
            "missed_block" -> "Missed block"
            else -> "Manual replan"
        }
        saveReport(
            CoachReportDto(
                id = "replan-${System.currentTimeMillis()}", type = "LIVE_RECALIBRATION", title = "Live Recalibration",
                createdPkt = "${now.toLocalDate()} ${Pkt.format(now.toLocalTime())}", alignmentScore = d.alignmentScore,
                summary = "$label. Now: ${res.activeBlock?.title ?: "no active block"}. ${res.activeBlock?.nextAction.orEmpty()}".trim(),
                fullUrl = (res.sourceLinks ?: d.sourceLinks).notionUrl,
            ),
        )
    }

    suspend fun coachDecision(reportId: String, adjustmentId: String, accept: Boolean): Result<String> = attempt {
        val res = repos.current().coachDecision(CoachDecisionRequest(reportId, adjustmentId, if (accept) "ACCEPT" else "REJECT"))
        db.coachReportDao().get(reportId)?.let { row ->
            val report = OsJson.decodeFromString(CoachReportDto.serializer(), row.json)
            val updated = report.copy(
                adjustments = report.adjustments.map { if (it.id == adjustmentId) it.copy(status = if (accept) "ACCEPTED" else "REJECTED") else it },
            )
            db.coachReportDao().put(row.copy(json = OsJson.encodeToString(CoachReportDto.serializer(), updated)))
        }
        val d = _dashboard.value
        if (d != null && res.roadmap.isNotEmpty()) setDashboard(d.copy(roadmap = res.roadmap), cache = !repos.isDemo)
        res.message.ifBlank { if (accept) "Rule applied." else "Dismissed." }
    }

    // ---------- Lock rules for the enforcer (work with no network) ----------

    fun blocksToday(): List<BlockDto> {
        val today = Pkt.today()
        val d = _dashboard.value
        return if (d != null && d.date == today.toString() && d.roadmap.isNotEmpty()) d.roadmap else engine.blocks(today)
    }

    fun activeBlockNow(): BlockDto? = ScheduleEngine.activeAt(blocksToday(), Pkt.now().toLocalTime())
}
