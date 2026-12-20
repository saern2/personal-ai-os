package com.personalaios.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Plain-English guard: no technical or productivity jargon in anything the user can read.
 * Scans string literals in the UI, overlay, notification and practice-data sources.
 */
class CopyTest {
    private val banned = listOf(
        "telemetry", "hard lock", "soft friction", "alignment", "enforcer", "gate", "bearer", "webhook",
        "PACKAGE_USAGE_STATS", "SYSTEM_ALERT_WINDOW", "DeviceAdminReceiver", "device admin",
        "demo", "seed mode", "n8n",
    )

    // Literals that are not shown to the user.
    private val allowed = listOf(
        "https://n8n.example.com", // placeholder address on the server setup screen
        "com.personalaios.app.TEST_GATE", // intent action
        "telemetry_sync", // background job name
    )

    private val root = listOf("src/main", "app/src/main", "android-app/app/src/main").map { File(it) }.first { it.isDirectory }
    private val code = File(root, "java/com/personalaios/app")

    private fun sources(): List<File> {
        val dirs = listOf("ui", "enforcer").map { File(code, it) }
        val files = dirs.flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() } +
            File(code, "data/repo/FakeRepository.kt") + File(code, "data/repo/OsStore.kt") +
            File(code, "data/schedule/ScheduleEngine.kt") + File(code, "telemetry/TelemetrySyncWorker.kt")
        // LockDecider matches Android class names; it has no user-facing text.
        return files.filter { it.name != "LockDecider.kt" }
    }

    private val literal = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val template = Regex("\\$\\{[^}]*\\}|\\$[A-Za-z_][A-Za-z0-9_.]*")

    private fun problems(text: String): List<String> {
        val plain = template.replace(text, " ")
        if (allowed.any { plain.contains(it) }) return emptyList()
        return banned.filter { Regex("(?i)(?<![A-Za-z])${Regex.escape(it)}(?![A-Za-z])").containsMatchIn(plain) }
    }

    @Test
    fun noJargonInUserFacingText() {
        val hits = mutableListOf<String>()
        for (file in sources()) {
            file.readLines().forEachIndexed { i, line ->
                if (line.trimStart().startsWith("//") || line.trimStart().startsWith("*") || line.trimStart().startsWith("import ")) return@forEachIndexed
                for (m in literal.findAll(line)) {
                    problems(m.groupValues[1]).forEach { hits += "${file.name}:${i + 1} \"$it\" in: ${m.groupValues[1]}" }
                }
            }
        }
        val strings = File(root, "res/values/strings.xml").readText()
        Regex(">([^<]+)<").findAll(strings).forEach { m -> problems(m.groupValues[1]).forEach { hits += "strings.xml \"$it\" in: ${m.groupValues[1]}" } }
        assertTrue("Jargon found:\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun tabsUsePlainNames() {
        val app = File(code, "ui/OsApp.kt").readText()
        for (name in listOf("Today", "Block", "Coach", "Settings")) assertTrue("$name tab missing", app.contains("Tab(\"$name\""))
    }
}
