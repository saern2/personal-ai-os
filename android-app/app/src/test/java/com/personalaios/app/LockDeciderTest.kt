package com.personalaios.app

import com.personalaios.app.enforcer.LockDecider
import com.personalaios.app.enforcer.LockDecision
import com.personalaios.app.enforcer.PassManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockDeciderTest {
    private val own = "com.personalaios.app"
    private val insta = "com.instagram.android"
    private val settings = "com.android.settings"

    private fun decide(
        pkg: String, cls: String? = null, hard: Boolean = false, soft: Boolean = true,
        hardPass: Boolean = false, softPass: Boolean = false,
    ) = LockDecider.decide(
        pkg = pkg, className = cls, ownPackage = own, exempt = setOf(settings, "com.google.android.dialer"),
        blocked = setOf(insta, "com.google.android.dialer"), hardBlockActive = hard, softFrictionAllDay = soft,
        hasHardPass = hardPass, hasSoftPass = softPass,
    )

    @Test
    fun unblockedAndOwnAppsAreAlwaysAllowed() {
        assertEquals(LockDecision.ALLOW, decide("com.whatsapp", hard = true))
        assertEquals(LockDecision.ALLOW, decide(own, hard = true))
    }

    @Test
    fun exemptAppsWinOverTheBlockedList() {
        assertEquals(LockDecision.ALLOW, decide("com.google.android.dialer", hard = true))
    }

    @Test
    fun blockedAppGetsSoftFrictionOutsideBlocksAndHardLockInside() {
        assertEquals(LockDecision.SOFT_FRICTION, decide(insta))
        assertEquals(LockDecision.HARD_LOCK, decide(insta, hard = true))
    }

    @Test
    fun softPassDoesNotOpenAHardLock() {
        assertEquals(LockDecision.ALLOW, decide(insta, softPass = true))
        assertEquals(LockDecision.HARD_LOCK, decide(insta, hard = true, softPass = true))
        assertEquals(LockDecision.ALLOW, decide(insta, hard = true, hardPass = true))
    }

    @Test
    fun settingsStaysUsableDuringHardLockExceptUninstallSurfaces() {
        assertEquals(LockDecision.ALLOW, decide(settings, "com.android.settings.Settings\$WifiSettingsActivity", hard = true))
        assertEquals(LockDecision.ALLOW, decide(settings, "com.android.settings.Settings\$TetherSettingsActivity", hard = true))
        assertEquals(LockDecision.HARD_LOCK, decide(settings, "com.android.settings.applications.specialaccess.deviceadmin.DeviceAdminAdd", hard = true))
        assertEquals(
            LockDecision.HARD_LOCK,
            decide("com.google.android.packageinstaller", "com.android.packageinstaller.UninstallerActivity", hard = true),
        )
        // Outside a Hard Lock block the admin can always be turned off.
        assertEquals(LockDecision.ALLOW, decide(settings, "com.android.settings.applications.specialaccess.deviceadmin.DeviceAdminAdd"))
    }

    @Test
    fun passesExpire() {
        var now = 0L
        val passes = PassManager { now }
        passes.grantHard(insta, 5)
        assertTrue(passes.hasHardPass(insta))
        assertFalse(passes.hasSoftPass(insta))
        now = 5 * 60_000L + 1
        assertFalse(passes.hasHardPass(insta))
    }
}
