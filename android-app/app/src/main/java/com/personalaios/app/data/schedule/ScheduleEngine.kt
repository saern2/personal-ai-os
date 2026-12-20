package com.personalaios.app.data.schedule

import com.personalaios.app.data.profile.OffWindow
import com.personalaios.app.data.profile.OperatingProfile
import com.personalaios.app.data.remote.BlockDto
import com.personalaios.app.data.remote.LockMode
import com.personalaios.app.data.remote.PowerStateDto
import com.personalaios.app.data.remote.QuotaKeys
import com.personalaios.app.util.Pkt
import com.personalaios.app.util.TimeWindow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

data class Prayer(val name: String, val jamaat: LocalTime, val silentWindow: TimeWindow)

/**
 * Pure-Kotlin schedule brain driven by operating_profile.json. Works with no network: it powers
 * Demo Mode and is the offline fallback for the lock enforcer.
 */
class ScheduleEngine(private val profile: OperatingProfile) {

    companion object {
        const val POWER_ON = "POWER_ON"
        const val LOAD_SHEDDING = "LOAD_SHEDDING"
        const val MASJID_PREFIX = "masjid-"
        const val UNI_REST_WINDOW = "13:50-15:00"

        /**
         * The block that governs [time]: of all blocks containing it, the one that started last
         * (a Jamaat window inside University wins over University). A Masjid window is never
         * a Hard Lock, even if a server roadmap marks an overlapping block HARD.
         */
        fun activeAt(blocks: List<BlockDto>, time: LocalTime): BlockDto? {
            val containing = blocks.filter { it.window()?.contains(time) == true }
            val masjid = containing.firstOrNull { it.id.contains(MASJID_PREFIX) }
            if (masjid != null) return masjid
            return containing.maxByOrNull { it.window()!!.start }
        }

        fun nextAfter(blocks: List<BlockDto>, time: LocalTime): BlockDto? =
            blocks.filter { !it.id.contains(MASJID_PREFIX) }
                .filter { it.window()?.start?.isAfter(time) == true }
                .minByOrNull { it.window()!!.start }
    }

    private fun shortDay(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    fun isUniDay(date: LocalDate): Boolean = shortDay(date) in profile.fixedCommitments.university.days
    fun isTuitionDay(date: LocalDate): Boolean = shortDay(date) in profile.fixedCommitments.tuition.days
    fun isMvpDay(date: LocalDate): Boolean = shortDay(date) in profile.weekendDeepTracks.mvpBuild.days
    fun isCourseDay(date: LocalDate): Boolean = shortDay(date) in profile.weekendDeepTracks.agenticAiCourse.days

    fun dayType(date: LocalDate): String = when {
        isUniDay(date) -> "university_day"
        isMvpDay(date) -> "weekend_mvp_build"
        isCourseDay(date) -> "weekend_ai_course"
        else -> "home_day"
    }

    // ---------- Load-shedding ----------

    private fun List<OffWindow>.toWindows(): List<TimeWindow> = mapNotNull {
        val s = Pkt.parse(it.start)
        val e = Pkt.parse(it.end)
        if (s != null && e != null && e.isAfter(s)) TimeWindow(s, e) else null
    }

    fun offWindows(date: LocalDate): List<TimeWindow> {
        val standard = profile.loadSheddingPkt.standardOffWindows.toWindows()
        val friday = profile.loadSheddingPkt.fridayEveningOverrideOff.toWindows()
        val windows = if (date.dayOfWeek == DayOfWeek.FRIDAY && friday.isNotEmpty()) {
            val eveningStart = friday.minOf { it.start }
            standard.filter { it.start.isBefore(eveningStart) } + friday
        } else {
            standard
        }
        return windows.sortedBy { it.start }
    }

    fun powerState(now: LocalDateTime): PowerStateDto {
        val time = now.toLocalTime()
        val today = offWindows(now.toLocalDate())
        val current = today.firstOrNull { it.contains(time) }
        if (current != null) {
            val drainAfter = Pkt.parse(profile.loadSheddingPkt.backupHardware.lateEveningDrainRiskAfterPkt)
            val alert = if (drainAfter != null && !time.isBefore(drainAfter)) {
                "Laptop battery drain risk — switch to phone-only tasks"
            } else {
                null
            }
            return PowerStateDto(LOAD_SHEDDING, Pkt.format(current.end), alert)
        }
        val nextOff = today.firstOrNull { it.start.isAfter(time) }?.start
            ?: offWindows(now.toLocalDate().plusDays(1)).firstOrNull()?.start
        val minutes = nextOff?.let { Pkt.minutesUntil(it, time) }
        val alert = if (minutes != null && minutes <= 30) "Blackout in ${minutes}m — charge laptop, Wi-Fi & Pixel now" else null
        return PowerStateDto(POWER_ON, nextOff?.let { Pkt.format(it) } ?: "", alert)
    }

    // ---------- Prayer anchors ----------

    fun prayers(date: LocalDate): List<Prayer> {
        val j = profile.prayerAnchors.jamaatDefaultsWinterPkt
        val before = profile.prayerAnchors.silentBufferBeforeMin.toLong()
        val after = profile.prayerAnchors.silentBufferAfterMin.toLong()
        val zuhr = if (isUniDay(date)) j.zuhrUniMonThu else j.zuhrHomeFriSun
        return listOf("Fajr" to j.fajr, "Zuhr" to zuhr, "Asr" to j.asr, "Maghrib" to j.maghrib, "Isha" to j.isha)
            .mapNotNull { (name, t) ->
                val time = Pkt.parse(t) ?: return@mapNotNull null
                Prayer(name, time, TimeWindow(time.minusMinutes(before), time.plusMinutes(after)))
            }
    }

    /** The prayer whose Masjid Silent window (10 min before to 15 min after Jamaat) contains [now]. */
    fun masjidWindow(now: LocalDateTime): Prayer? =
        prayers(now.toLocalDate()).firstOrNull { it.silentWindow.contains(now.toLocalTime()) }

    /** Short prayer window for the Today status pill, e.g. "After Isha". */
    fun anchorShort(now: LocalDateTime): String {
        masjidWindow(now)?.let { return "${it.name} prayer" }
        val time = now.toLocalTime()
        val list = prayers(now.toLocalDate())
        val last = list.lastOrNull { !it.jamaat.isAfter(time) }
        return if (last != null) "After ${last.name}" else "Before ${list.firstOrNull()?.name ?: "Fajr"}"
    }

    fun anchorLabel(now: LocalDateTime): String {
        val time = now.toLocalTime()
        val list = prayers(now.toLocalDate())
        masjidWindow(now)?.let { return "${it.name} Jamaat ${Pkt.format(it.jamaat)} · Masjid Silent" }
        val last = list.lastOrNull { !it.jamaat.isAfter(time) }
        val next = list.firstOrNull { it.jamaat.isAfter(time) }
        return when {
            last == null && next != null -> "Pre-${next.name} · ${next.name} ${Pkt.format(next.jamaat)}"
            last != null && next != null -> "After ${last.name} · ${next.name} ${Pkt.format(next.jamaat)}"
            last != null -> "After ${last.name} · Sleep ${profile.userProfile.sleepTargetPkt}"
            else -> "Today"
        }
    }

    // ---------- Daily blocks ----------

    fun blocks(date: LocalDate): List<BlockDto> {
        val q = profile.dailyMandatoryQuotas
        val out = mutableListOf<BlockDto>()
        val uni = isUniDay(date)

        fun add(
            key: String, title: String, anchor: String, range: String, lock: String,
            proof: String, next: String, quota: String? = null,
        ) {
            val w = Pkt.window(range) ?: return
            out += BlockDto(
                id = "$date-$key", title = title, anchor = anchor,
                startPkt = Pkt.format(w.start), endPkt = Pkt.format(w.end),
                lockMode = lock, proofRequired = proof, nextAction = next, quotaKey = quota,
            )
        }

        val wake = profile.userProfile.wakeTimePkt
        val emailStart = q.emailOutreach.triggerWindowPkt.substringBefore("-")
        val publishStart = q.snapLenses.primaryPublishWindowPkt.substringBefore("-")
        add("morning-lock", "Morning plan", "Pre-Fajr", "$wake-$emailStart", LockMode.SOFT,
            "None", "Read today's roadmap. Pick the one thing that must not slip.")
        add("email-launch", "Launch ${q.emailOutreach.target} outreach emails", "Pre-Fajr", "$emailStart-$publishStart",
            LockMode.SOFT, "Server run check", "Tap Start on the Emails card.", QuotaKeys.EMAIL)
        add("snap-publish", "Publish ${q.snapLenses.target} Snap Lenses", "Pre-Fajr", q.snapLenses.primaryPublishWindowPkt,
            LockMode.HARD, "Count log of lenses published",
            "Publish ${q.snapLenses.target / q.snapLenses.accounts.coerceAtLeast(1)} lenses on each of ${q.snapLenses.accounts} accounts for US evening traffic.",
            QuotaKeys.SNAP)

        if (uni) {
            add("university", "University", "Campus", profile.fixedCommitments.university.windowPkt, LockMode.SOFT,
                "None", "Use free gaps for phone-only DMs. Tap Free Hour when one opens.")
            // Between Zuhr at university and the 3:00 PM bus. 15:45 is kept free: power returns then.
            add("nap", "Midday rest", "After Zuhr", UNI_REST_WINDOW, LockMode.NONE,
                "None", "Rest before the 3:00 PM bus. Phone face down.")
        } else {
            add("snap-overflow", "Lens overflow publish", "After Fajr", q.snapLenses.holidayOverflowPkt, LockMode.HARD,
                "Count log of lenses published", "Finish any lenses left from the morning sprint.", QuotaKeys.SNAP)
            if (isMvpDay(date)) {
                add("mvp", "MVP Build deep work", "Morning", profile.weekendDeepTracks.mvpBuild.primaryWindowPkt,
                    LockMode.HARD, "Photo or commit note", "Ship one visible slice of the MVP. Laptop on battery from 09:45.", "mvp")
            }
            if (isCourseDay(date)) {
                add("ai-course", "Agentic AI Course", "Morning", profile.weekendDeepTracks.agenticAiCourse.primaryWindowPkt,
                    LockMode.HARD, "Photo of notes", "Complete one module. Use downloaded lessons during the outage.", "ai_course")
            }
            val nap = profile.userProfile.middayNapMinutes.toLong()
            val napStart = LocalTime.of(14, 20)
            add("nap", "Midday rest (${nap} min)", "After Zuhr",
                "${Pkt.format(napStart)}-${Pkt.format(napStart.plusMinutes(nap))}", LockMode.NONE,
                "None", "Phone face down. Alarm set.")
        }

        if (isTuitionDay(date)) {
            add("tuition", "Tuition", "Asr to Maghrib", profile.fixedCommitments.tuition.windowPkt, LockMode.SOFT,
                "None", "Teach. Maghrib break at ${profile.prayerAnchors.jamaatDefaultsWinterPkt.maghrib}.")
        }
        add("branding", "Personal branding post", "After Maghrib", q.personalBranding.primaryWindowPkt, LockMode.HARD,
            "Count log of platforms posted", "Post today's piece on ${q.personalBranding.platforms.joinToString(", ")}.",
            QuotaKeys.BRANDING)
        add("dm-sprint", "Personalized DM sprint", "After Isha", q.dmOutreach.primaryWindowPkt, LockMode.HARD,
            "Count log of DMs sent", "Send ${q.dmOutreach.targetMin}-${q.dmOutreach.targetMax} personalized DMs from the phone.",
            QuotaKeys.DM)
        add("snap-create", "Create tomorrow's lenses", "Night", q.snapLenses.projectCreationWindowPkt, LockMode.HARD,
            "Photo of project list", "Build tomorrow's ${q.snapLenses.target} lens projects on laptop battery.", QuotaKeys.SNAP)
        val createEnd = q.snapLenses.projectCreationWindowPkt.substringAfter("-")
        add("evening-audit", "Evening Review", "Night", "$createEnd-${profile.userProfile.sleepTargetPkt}",
            LockMode.SOFT, "None", "Read tonight's review in Coach. Apply or skip tomorrow's changes.")

        // Masjid anchor windows: silent buffer around each Jamaat. Never a Hard Lock.
        for (p in prayers(date)) {
            out += BlockDto(
                id = "$date-$MASJID_PREFIX${p.name.lowercase()}",
                title = "${p.name} Jamaat", anchor = p.name,
                startPkt = Pkt.format(p.silentWindow.start), endPkt = Pkt.format(p.silentWindow.end),
                lockMode = LockMode.NONE, proofRequired = "None",
                nextAction = "Masjid. Phone on silent until ${Pkt.format(p.silentWindow.end)}.",
            )
        }
        return out.sortedBy { it.window()?.start }
    }

    fun activeBlock(now: LocalDateTime): BlockDto? = activeAt(blocks(now.toLocalDate()), now.toLocalTime())
}
