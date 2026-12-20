package com.personalaios.app.enforcer

/** Answers to the 5-Question Anti-Dopamine Emergency Unlock Gate. */
data class GateAnswers(
    val task: String = "",
    /** 'A' advances #1 quota, 'B' time-sensitive obligation, 'C' impulse/dopamine craving. */
    val category: Char? = null,
    val delayCost: String = "",
    val minutes: Int? = null,
    val stopSignal: String = "",
    /** true = "I will defend this in tonight's audit", false = "it is avoidance". */
    val defend: Boolean? = null,
) {
    /** Wire format for `answers[5]` in POST /unlock/evaluate. */
    fun toWire(): List<String> = listOf(
        task.trim(),
        when (category) {
            'A' -> "A: Advances today's #1 quota"
            'B' -> "B: Genuine time-sensitive obligation"
            'C' -> "C: Impulse / dopamine craving"
            else -> ""
        },
        delayCost.trim(),
        "${minutes ?: 0} min; stop signal: ${stopSignal.trim()}",
        if (defend == true) "DEFEND: I will defend this in tonight's 11:15 PM audit" else "AVOIDANCE: I admit this is avoidance",
    )
}

/** Local, offline validation of gate answers. Pure Kotlin so it is unit-tested. */
object AnswerValidator {
    const val MIN_TASK_CHARS = 15
    val ALLOWED_MINUTES = listOf(3, 5, 10)
    private val vague = listOf("check", "quick", "quickly", "bored", "scroll", "browse", "just looking", "kill time", "nothing")

    fun taskError(task: String): String? {
        val t = task.trim()
        if (t.length < MIN_TASK_CHARS) return "Name one specific thing (at least $MIN_TASK_CHARS characters)."
        val lower = t.lowercase()
        val hit = vague.firstOrNull { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(lower) }
        return if (hit != null) "\"$hit\" is not a task. Say exactly what you will do." else null
    }

    const val STEPS = 5

    /** Problems with one step (0-based) of the one-question-at-a-time flow. */
    fun stepErrors(step: Int, a: GateAnswers): List<String> = when (step) {
        0 -> listOfNotNull(taskError(a.task))
        1 -> if (a.category == null) listOf("Pick the one that is true.") else emptyList()
        2 -> if (a.delayCost.trim().length < 10) listOf("Say what actually goes wrong if you wait.") else emptyList()
        3 -> buildList {
            if (a.minutes == null || a.minutes !in ALLOWED_MINUTES) add("Pick 3, 5 or 10 minutes.")
            if (a.stopSignal.trim().length < 5) add("Write the exact moment you will stop.")
        }
        4 -> if (a.defend == null) listOf("Pick an answer.") else emptyList()
        else -> emptyList()
    }

    /** Returns one message per problem across all steps; empty means the answers can be sent. */
    fun validate(a: GateAnswers): List<String> = (0 until STEPS).flatMap { stepErrors(it, a) }
}
