package com.personalaios.app

import com.personalaios.app.data.remote.ApiKeyRequest
import com.personalaios.app.data.remote.AppUsageDto
import com.personalaios.app.data.remote.DashboardDto
import com.personalaios.app.data.remote.OsJson
import com.personalaios.app.data.remote.ProofSubmitRequest
import com.personalaios.app.data.remote.TelemetrySyncRequest
import com.personalaios.app.data.remote.TelemetrySyncResponse
import com.personalaios.app.data.remote.UnlockEvaluateRequest
import com.personalaios.app.data.remote.UnlockEvaluateResponse
import com.personalaios.app.data.remote.UnlockLogDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the snake_case wire names of CLAUDE.md Section 6. */
class ContractTest {
    @Test
    fun requestsUseSnakeCaseKeys() {
        val proof = OsJson.encodeToString(
            ProofSubmitRequest.serializer(),
            ProofSubmitRequest(blockId = "b1", quotaKey = "snap_lenses", incrementBy = 3, note = "n", imageBase64Optional = "AAAA"),
        )
        for (key in listOf("\"block_id\"", "\"quota_key\"", "\"increment_by\"", "\"note\"", "\"image_base64_optional\"")) {
            assertTrue("$key missing in $proof", proof.contains(key))
        }
        val unlock = OsJson.encodeToString(
            UnlockEvaluateRequest.serializer(),
            UnlockEvaluateRequest(appPackage = "p", appName = "n", remainingQuotas = mapOf("snap_lenses" to 4), answers = listOf("a")),
        )
        for (key in listOf("\"app_package\"", "\"app_name\"", "\"remaining_quotas\"", "\"snap_lenses\"", "\"answers\"")) {
            assertTrue("$key missing in $unlock", unlock.contains(key))
        }
    }

    @Test
    fun usageSyncCarriesBlockedPackagesAndQueuedLogs() {
        val body = OsJson.encodeToString(
            TelemetrySyncRequest.serializer(),
            TelemetrySyncRequest(
                windowStartPkt = "2026-12-21 20:00", windowEndPkt = "2026-12-21 21:00", batteryPercent = 64, unlockCount = 9,
                apps = listOf(AppUsageDto("com.instagram.android", "Instagram", 1380, 4)),
                unlockLogs = listOf(UnlockLogDto(atPkt = "2026-12-21 20:41", appPackage = "p", decision = "FORCED", mode = "offline")),
                blockedPackages = listOf("com.instagram.android"),
            ),
        )
        for (key in listOf(
            "\"window_start_pkt\"", "\"window_end_pkt\"", "\"battery_percent\"", "\"unlock_count\"", "\"apps\"",
            "\"foreground_seconds\"", "\"launch_count\"", "\"unlock_logs\"", "\"at_pkt\"", "\"approved_minutes\"",
            "\"blocked_packages\":[\"com.instagram.android\"]",
        )) {
            assertTrue("$key missing in $body", body.contains(key))
        }
        val reply = OsJson.decodeFromString(
            TelemetrySyncResponse.serializer(),
            """{"status":"ok","drift_alert":{"message":"23 minutes went to Instagram.","suggested_action":"Close it."}}""",
        )
        assertEquals("Close it.", reply.driftAlert?.suggestedAction)
    }

    @Test
    fun apiKeyRequestKeepsItsWireName() {
        val body = OsJson.encodeToString(ApiKeyRequest.serializer(), ApiKeyRequest("sk-or-v1-x", "f", "s"))
        for (key in listOf("\"claude_api_key\"", "\"fast_model_id\"", "\"strategic_model_id\"")) {
            assertTrue("$key missing in $body", body.contains(key))
        }
    }

    @Test
    fun dashboardResponseDecodes() {
        val json = """
            {"date":"2026-12-21","day_type":"university_day","alignment_score":72,
             "power_state":{"status":"POWER_ON","next_change_pkt":"17:45","alert":null},
             "quotas":{"snap_lenses":{"done":6,"target":20},"email_outreach":{"done":60,"target":60},
                       "dm_outreach":{"done":0,"target":20},"branding_posts":{"done":1,"target":4}},
             "active_block":{"id":"b1","title":"DM sprint","anchor":"After Isha","start_pkt":"20:00","end_pkt":"21:30",
                             "lock_mode":"HARD","proof_required":"count","next_action":"Send DMs"},
             "roadmap":[],"source_links":{"notion_url":"https://n","sheet_url":"https://s"},"future_field":1}
        """.trimIndent()
        val d = OsJson.decodeFromString(DashboardDto.serializer(), json)
        assertEquals(72, d.alignmentScore)
        assertEquals("17:45", d.powerState.nextChangePkt)
        assertEquals(6, d.quotas.snapLenses.done)
        assertEquals(4, d.quotas.brandingPosts.target)
        assertTrue(d.activeBlock!!.isHard)
        assertEquals("21:30", d.activeBlock!!.endPkt)
        assertEquals("https://s", d.sourceLinks.sheetUrl)
        assertEquals(14, d.quotas.remaining()["snap_lenses"])
    }

    @Test
    fun unlockVerdictDecodes() {
        val r = OsJson.decodeFromString(
            UnlockEvaluateResponse.serializer(),
            """{"decision":"APPROVE","approved_minutes":5,"coach_feedback":"ok","rationalization_detected":false}""",
        )
        assertEquals("APPROVE", r.decision)
        assertEquals(5, r.approvedMinutes)
    }
}
