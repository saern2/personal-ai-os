package com.personalaios.app

import com.personalaios.app.data.remote.ApiFactory
import com.personalaios.app.enforcer.AnswerValidator
import com.personalaios.app.enforcer.GateAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerValidatorTest {
    private val good = GateAnswers(
        task = "Reply to Ahmed about the client invoice",
        category = 'B',
        delayCost = "He is waiting to pay today and leaves at 6",
        minutes = 5,
        stopSignal = "the reply is sent",
        defend = true,
    )

    @Test
    fun shortOrVagueTasksAreRejected() {
        assertNotNull(AnswerValidator.taskError("reply"))
        assertNotNull(AnswerValidator.taskError("just a quick look at my messages"))
        assertNotNull(AnswerValidator.taskError("I am bored and want to see reels"))
        assertNotNull(AnswerValidator.taskError("check the notifications I got today"))
        assertNull(AnswerValidator.taskError(good.task))
        // "checkout" is a real word, not the vague "check".
        assertNull(AnswerValidator.taskError("Finish the checkout for the hosting invoice"))
    }

    @Test
    fun completeAnswersPass() {
        assertTrue(AnswerValidator.validate(good).isEmpty())
    }

    @Test
    fun everyMissingAnswerIsReported() {
        assertEquals(6, AnswerValidator.validate(GateAnswers()).size)
        assertEquals(1, AnswerValidator.validate(good.copy(minutes = 7)).size)
        assertEquals(1, AnswerValidator.validate(good.copy(defend = null)).size)
    }

    @Test
    fun eachStepIsCheckedOnItsOwn() {
        assertEquals(5, AnswerValidator.STEPS)
        for (step in 0 until AnswerValidator.STEPS) {
            assertTrue("step $step should pass", AnswerValidator.stepErrors(step, good).isEmpty())
            assertTrue("step $step should fail when empty", AnswerValidator.stepErrors(step, GateAnswers()).isNotEmpty())
        }
        // A later step being empty must not hold up an earlier one.
        assertTrue(AnswerValidator.stepErrors(0, GateAnswers(task = good.task)).isEmpty())
        assertEquals(2, AnswerValidator.stepErrors(3, GateAnswers()).size)
        // All steps together are exactly the full validation.
        val partial = good.copy(category = null, stopSignal = "")
        assertEquals(AnswerValidator.validate(partial), (0 until AnswerValidator.STEPS).flatMap { AnswerValidator.stepErrors(it, partial) })
    }

    @Test
    fun wireFormatHasFiveAnswers() {
        val wire = good.toWire()
        assertEquals(5, wire.size)
        assertTrue(wire[1].startsWith("B"))
        assertTrue(wire[3].startsWith("5 min"))
        assertTrue(wire[4].startsWith("DEFEND"))
        assertTrue(good.copy(defend = false).toWire()[4].startsWith("AVOIDANCE"))
    }

    @Test
    fun baseUrlIsNormalizedAndHttpsOnly() {
        assertEquals("https://n8n.example.com/", ApiFactory.normalize("https://n8n.example.com"))
        assertEquals("https://n8n.example.com/", ApiFactory.normalize(" https://n8n.example.com/webhook/ "))
        assertEquals("https://n8n.example.com/", ApiFactory.normalize("https://n8n.example.com/webhook/os"))
        assertNull(ApiFactory.normalize("http://n8n.example.com"))
        assertNull(ApiFactory.normalize(""))
        assertNull(ApiFactory.normalize("https://"))
    }
}
