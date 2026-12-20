package com.personalaios.app.enforcer

enum class LockDecision { ALLOW, SOFT_FRICTION, HARD_LOCK }

/** Pure decision logic for the foreground-app watcher. Unit-tested. */
object LockDecider {

    /**
     * Screens that would let the user remove the enforcer. Only these exact screens are covered,
     * and only during a Hard Lock, so normal Settings (Wi-Fi, hotspot, battery) always works.
     */
    fun isUninstallSurface(pkg: String, className: String?): Boolean {
        val cls = className.orEmpty()
        if (pkg.endsWith(".packageinstaller") && cls.contains("Uninstall", ignoreCase = true)) return true
        if (cls.contains("DeviceAdminAdd") || cls.contains("DeviceAdminSettings")) return true
        return false
    }

    fun decide(
        pkg: String,
        className: String?,
        ownPackage: String,
        exempt: Set<String>,
        blocked: Set<String>,
        hardBlockActive: Boolean,
        softFrictionAllDay: Boolean,
        hasHardPass: Boolean,
        hasSoftPass: Boolean,
    ): LockDecision {
        if (pkg == ownPackage) return LockDecision.ALLOW
        if (hardBlockActive && isUninstallSurface(pkg, className)) {
            return if (hasHardPass) LockDecision.ALLOW else LockDecision.HARD_LOCK
        }
        if (pkg in exempt || pkg !in blocked) return LockDecision.ALLOW
        if (hasHardPass) return LockDecision.ALLOW
        if (hardBlockActive) return LockDecision.HARD_LOCK
        if (!softFrictionAllDay || hasSoftPass) return LockDecision.ALLOW
        return LockDecision.SOFT_FRICTION
    }
}
