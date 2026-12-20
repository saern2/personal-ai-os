package com.personalaios.app.data.remote

/**
 * The AI key may come from OpenRouter (sk-or-v1-...) or Anthropic (sk-ant-...). The phone only checks
 * the shape; the server picks the provider from the prefix and validates the key with that provider.
 * The wire field stays `claude_api_key` for both.
 */
object AiKey {
    const val OPENROUTER_PREFIX = "sk-or-v1-"
    const val ANTHROPIC_PREFIX = "sk-ant-"

    const val ANTHROPIC_FAST = "claude-haiku-5-5"
    const val ANTHROPIC_STRATEGIC = "claude-sonnet-5-5"
    const val OPENROUTER_FAST = "anthropic/claude-haiku-5.5"
    const val OPENROUTER_STRATEGIC = "anthropic/claude-sonnet-5.5"

    fun isOpenRouter(key: String): Boolean = key.trim().startsWith(OPENROUTER_PREFIX)
    fun isAnthropic(key: String): Boolean = key.trim().startsWith(ANTHROPIC_PREFIX)

    fun isAccepted(key: String): Boolean {
        val k = key.trim()
        return (isOpenRouter(k) || isAnthropic(k)) && k.length >= 20 && k.none { it.isWhitespace() }
    }

    /** "sk-or-v1-…wxyz" / "sk-ant-…wxyz". Empty for anything that is not an accepted key. */
    fun mask(key: String): String {
        val k = key.trim()
        if (!isAccepted(k)) return ""
        return (if (isOpenRouter(k)) OPENROUTER_PREFIX else ANTHROPIC_PREFIX) + "…" + k.takeLast(4)
    }

    /**
     * Model name to show for [key]. Only an untouched default is swapped for the matching provider's
     * default; a name the user typed is always kept.
     */
    fun suggestModel(key: String, current: String, fast: Boolean): String {
        val anthropic = if (fast) ANTHROPIC_FAST else ANTHROPIC_STRATEGIC
        val openRouter = if (fast) OPENROUTER_FAST else OPENROUTER_STRATEGIC
        val value = current.trim()
        return when {
            isOpenRouter(key) && (value.isEmpty() || value == anthropic) -> openRouter
            isAnthropic(key) && (value.isEmpty() || value == openRouter) -> anthropic
            else -> current
        }
    }
}
