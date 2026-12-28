package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartAssistantTest {
    @Test fun geminiIsTheDefaultAndOnlyOneAssistantIsStored() {
        assertEquals(SmartAssistant.GEMINI, SmartAssistant.fromStored(null))
        assertEquals(SmartAssistant.GEMINI, SmartAssistant.fromStored("both"))
        assertEquals(SmartAssistant.CHATGPT, SmartAssistant.fromStored("chatgpt"))
        assertEquals(SmartAssistant.GEMINI.id, KeyboardPreferences().smartAssistant)
    }

    @Test fun chatGptReadsTheQuestionFromItsAddressAndGeminiDoesNot() {
        assertEquals("https://chatgpt.com/?q=a+%26+b", SmartAssistant.CHATGPT.pageUrl("a & b"))
        assertEquals("https://gemini.google.com/app", SmartAssistant.GEMINI.pageUrl("a & b"))
        assertEquals("https://www.google.com/search?udm=50&q=a+%26+b", SmartAssistant.geminiFallbackUrl("a & b"))
    }

    @Test fun questionsAreOnlyTypedIntoTheAssistantsOwnSite() {
        assertTrue(SmartAssistant.GEMINI.owns("https://gemini.google.com/app/abc"))
        assertTrue(SmartAssistant.CHATGPT.owns("https://chatgpt.com/?q=%D9%85 x"))
        assertFalse(SmartAssistant.GEMINI.owns("https://www.google.com/search?udm=50&q=x"))
        assertFalse(SmartAssistant.CHATGPT.owns("https://chatgpt.com.example.org/"))
        assertFalse(SmartAssistant.CHATGPT.owns(null))
    }

    @Test fun theQuestionCannotBreakOutOfTheScriptString() {
        assertEquals("\"a\\\"b\\\\c\\u000ad\\u003c\\u2028\"", SmartAssistantScript.jsString("a\"b\\c\nd<\u2028"))
        val script = SmartAssistantScript.send("ما هذا؟", fromAddress = false, round = 2, verifying = true)
        assertTrue(script.startsWith("(function (question, fromAddress, round, verifying)"))
        assertTrue(script.endsWith("(\"ما هذا؟\", false, 2, true)"))
    }

    @Test fun aClickIsVerifiedAndAMissingBoxBecomesUnavailable() {
        val policy = SmartAssistantSendPolicy
        assertEquals(SmartAssistantNext.FILL, policy.next("wait", 0, verifying = false))
        assertEquals(SmartAssistantNext.VERIFY, policy.next("clicked", 3, verifying = false))
        assertEquals(SmartAssistantNext.SENT, policy.next("sent", 0, verifying = true))
        assertEquals(SmartAssistantNext.VERIFY, policy.next("pending", 0, verifying = true))
        assertEquals(SmartAssistantNext.RETRY, policy.next("pending", policy.MAX_VERIFY_ATTEMPTS, verifying = true))
        assertEquals(
            SmartAssistantNext.PRESS_SEND,
            policy.next("pending", policy.MAX_VERIFY_ATTEMPTS, verifying = true, round = policy.MAX_ROUNDS),
        )
        assertEquals(SmartAssistantNext.UNAVAILABLE, policy.next("wait", policy.MAX_FILL_ATTEMPTS, verifying = false))
        assertEquals(SmartAssistantNext.UNAVAILABLE, policy.next("blocked", policy.MAX_FILL_ATTEMPTS, verifying = false))
        assertEquals(SmartAssistantNext.PRESS_SEND, policy.next("filled", policy.MAX_FILL_ATTEMPTS, verifying = false))
    }

    @Test fun eachSearchButtonClosesItsOwnPanelAndSwitchesFromTheOther() {
        val close = ToolbarSearchTogglePolicy::shouldCloseSearch
        assertTrue(close("google", true, false, false))
        assertTrue(close("google", true, true, true))
        assertFalse(close("google", true, false, true))
        assertFalse(close("google", true, true, false))
    }
}
