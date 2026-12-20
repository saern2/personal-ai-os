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
        if (t.length < MIN_TASK_CHARS) return "Name one specific task (at least $MIN_TASK_CHARS characters)."
        val lower = t.lowercase()
        val hit = vague.firstOrNull { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(lower) }
        return if (hit != null) "\"$hit\" is not a task. Say exactly what you will do." else null
    }

    /** Returns one message per problem; empty means the form can be submitted. */
    fun validate(a: GateAnswers): List<String> {
        val errors = mutableListOf<String>()
        taskError(a.task)?.let { errors += "Q1: $it" }
        if (a.category == null) errors += "Q2: Pick a category."
        if (a.delayCost.trim().length < 10) errors += "Q3: Describe the concrete harm of waiting."
        if (a.minutes == null || a.minutes !in ALLOWED_MINUTES) errors += "Q4: Pick 3, 5 or 10 minutes."
        if (a.stopSignal.trim().length < 5) errors += "Q4: Write your exact stop signal."
        if (a.defend == null) errors += "Q5: Answer the honesty check."
        return errors
    }
}
