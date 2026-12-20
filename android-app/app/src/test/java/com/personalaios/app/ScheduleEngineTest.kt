package com.personalaios.app

import com.personalaios.app.data.profile.ProfileLoader
import com.personalaios.app.data.remote.LockMode
import com.personalaios.app.data.schedule.ScheduleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Runs against the real /context/operating_profile.json so the file and the code cannot drift. */
class ScheduleEngineTest {
    private val profile = ProfileLoader.parse(
        listOf("../../context/operating_profile.json", "../context/operating_profile.json", "context/operating_profile.json")
            .map { File(it) }.first { it.exists() }.readText(),
    )
    private val engine = ScheduleEngine(profile)

    private val monday: LocalDate = LocalDate.of(2026, 12, 21)
    private val friday: LocalDate = LocalDate.of(2026, 12, 25)
    private val sunday: LocalDate = LocalDate.of(2026, 12, 27)

    private fun at(date: LocalDate, h: Int, m: Int): LocalDateTime = date.atTime(h, m)

    @Test
    fun profileParses() {
        assertEquals("Asia/Karachi", profile.userProfile.timezone)
        assertEquals(20, profile.dailyMandatoryQuotas.snapLenses.target)
        assertEquals(60, profile.dailyMandatoryQuotas.emailOutreach.target)
        assertEquals(4, profile.loadSheddingPkt.standardOffWindows.size)
        assertEquals(45, profile.antiDistractionRules.emergencyMinReflectionSeconds)
        assertEquals(180, profile.antiDistractionRules.offlineFailsafeCountdownSeconds)
        assertTrue("15:45" in profile.loadSheddingPkt.criticalChargeAlertsPkt)
    }

    @Test
    fun powerIsOnAt1600UntilEveningBlackout() {
        val p = engine.powerState(at(monday, 16, 0))
        assertEquals(ScheduleEngine.POWER_ON, p.status)
        assertEquals("17:45", p.nextChangePkt)
    }

    @Test
    fun standardEveningIsOneSixHourBlackout() {
        val p = engine.powerState(at(monday, 20, 30))
        assertEquals(ScheduleEngine.LOAD_SHEDDING, p.status)
        assertEquals("23:45", p.nextChangePkt)
    }

    @Test
    fun fridayEveningHasPowerBetween1945And2145() {
        assertEquals(ScheduleEngine.LOAD_SHEDDING, engine.powerState(at(friday, 18, 0)).status)
        val on = engine.powerState(at(friday, 20, 30))
        assertEquals(ScheduleEngine.POWER_ON, on.status)
        assertEquals("21:45", on.nextChangePkt)
        assertEquals(ScheduleEngine.LOAD_SHEDDING, engine.powerState(at(friday, 22, 0)).status)
    }

    @Test
    fun lateNightPowerPointsAtTomorrowMorning() {
        val p = engine.powerState(at(monday, 23, 50))
        assertEquals(ScheduleEngine.POWER_ON, p.status)
        assertEquals("05:45", p.nextChangePkt)
    }

    @Test
    fun zuhrDependsOnUniversityDay() {
        assertEquals("13:30", engine.prayers(monday).first { it.name == "Zuhr" }.jamaat.toString())
        assertEquals("14:00", engine.prayers(friday).first { it.name == "Zuhr" }.jamaat.toString())
    }

    @Test
    fun morningLensSprintIsHardLock() {
        val b = engine.activeBlock(at(monday, 5, 30))
        assertNotNull(b)
        assertTrue(b!!.isHard)
        assertEquals("snap_lenses", b.quotaKey)
    }

    @Test
    fun masjidWindowIsNeverHardLock() {
        // Maghrib 17:40 with a 10-minute lead: 17:30-17:55.
        assertNotNull(engine.masjidWindow(at(monday, 17, 32)))
        assertNull(engine.masjidWindow(at(monday, 17, 56)))
        val b = engine.activeBlock(at(monday, 17, 45))
        assertNotNull(b)
        assertEquals(LockMode.NONE, b!!.lockMode)
        for (date in listOf(monday, friday, sunday)) {
            for (p in engine.prayers(date)) {
                val block = engine.activeBlock(date.atTime(p.jamaat))
                assertFalse("${p.name} on $date must not be Hard Lock", block?.isHard == true)
            }
        }
    }

    @Test
    fun universityDayRestIsBetweenZuhrAndTheBus() {
        val rest = engine.blocks(monday).single { it.id.endsWith("-nap") }
        assertEquals("13:50", rest.startPkt)
        assertEquals("15:00", rest.endPkt)
        assertFalse(rest.isHard)
        // 15:45 is when power returns at home: nothing rest-related may sit there any more.
        assertTrue(engine.activeBlock(at(monday, 14, 30))!!.id.endsWith("-nap"))
        assertFalse(engine.activeBlock(at(monday, 15, 50))?.id.orEmpty().endsWith("-nap"))
        // The rest starts after the Zuhr prayer window at university has closed.
        assertNull(engine.masjidWindow(at(monday, 13, 50)))
        // Home days keep their own slot.
        assertEquals("14:20", engine.blocks(friday).single { it.id.endsWith("-nap") }.startPkt)
    }

    @Test
    fun weekendDeepTracksStayOnTheirDays() {
        assertTrue(engine.blocks(friday).any { it.quotaKey == "mvp" })
        assertTrue(engine.blocks(sunday).any { it.quotaKey == "ai_course" })
        assertFalse(engine.blocks(monday).any { it.quotaKey == "mvp" || it.quotaKey == "ai_course" })
        assertFalse(engine.blocks(sunday).any { it.id.endsWith("tuition") })
        assertTrue(engine.blocks(monday).any { it.id.endsWith("university") })
    }
}
