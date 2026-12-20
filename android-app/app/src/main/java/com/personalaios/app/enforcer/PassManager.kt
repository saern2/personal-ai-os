package com.personalaios.app.enforcer

import java.util.concurrent.ConcurrentHashMap

/**
 * Single-app, time-boxed passes. Kept in memory on purpose: if the process dies the pass is lost
 * and the app simply relocks, which is the safe direction.
 */
class PassManager(private val clock: () -> Long = System::currentTimeMillis) {
    private val hard = ConcurrentHashMap<String, Long>()
    private val soft = ConcurrentHashMap<String, Long>()

    fun grantHard(pkg: String, minutes: Int) { hard[pkg] = clock() + minutes * 60_000L }
    fun grantSoft(pkg: String, minutes: Int) { soft[pkg] = clock() + minutes * 60_000L }

    fun hasHardPass(pkg: String): Boolean = active(hard, pkg)
    fun hasSoftPass(pkg: String): Boolean = active(soft, pkg)

    private fun active(map: ConcurrentHashMap<String, Long>, pkg: String): Boolean {
        val until = map[pkg] ?: return false
        if (clock() < until) return true
        map.remove(pkg)
        return false
    }
}
