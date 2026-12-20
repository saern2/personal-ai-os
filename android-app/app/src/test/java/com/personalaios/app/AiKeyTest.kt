package com.personalaios.app

import com.personalaios.app.data.remote.AiKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both key types are accepted; the server picks the provider from the prefix. */
class AiKeyTest {
    private val openRouter = "sk-or-v1-" + "a".repeat(40) + "wxyz"
    private val anthropic = "sk-ant-" + "b".repeat(40) + "qrst"

    @Test
    fun acceptsOpenRouterAndAnthropicKeys() {
        assertTrue(AiKey.isAccepted(openRouter))
        assertTrue(AiKey.isAccepted(anthropic))
        assertTrue(AiKey.isAccepted("  $openRouter  "))
        assertFalse(AiKey.isAccepted("sk-proj-" + "c".repeat(40)))
        assertFalse(AiKey.isAccepted("sk-ant-short"))
        assertFalse(AiKey.isAccepted("sk-or-v1-has a space inside it 123"))
        assertFalse(AiKey.isAccepted(""))
    }

    @Test
    fun maskKeepsThePrefixAndLastFour() {
        assertEquals("sk-or-v1-…wxyz", AiKey.mask(openRouter))
        assertEquals("sk-ant-…qrst", AiKey.mask(anthropic))
        assertEquals("", AiKey.mask("not-a-key"))
    }

    @Test
    fun suggestsProviderModelNamesOnlyForUntouchedDefaults() {
        assertEquals(AiKey.OPENROUTER_FAST, AiKey.suggestModel(openRouter, AiKey.ANTHROPIC_FAST, fast = true))
        assertEquals(AiKey.OPENROUTER_STRATEGIC, AiKey.suggestModel(openRouter, AiKey.ANTHROPIC_STRATEGIC, fast = false))
        assertEquals(AiKey.ANTHROPIC_FAST, AiKey.suggestModel(anthropic, AiKey.OPENROUTER_FAST, fast = true))
        assertEquals("my/custom-model", AiKey.suggestModel(openRouter, "my/custom-model", fast = true))
        assertEquals(AiKey.ANTHROPIC_FAST, AiKey.suggestModel("sk-", AiKey.ANTHROPIC_FAST, fast = true))
    }
}
