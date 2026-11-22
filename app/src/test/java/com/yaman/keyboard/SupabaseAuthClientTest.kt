package com.yaman.keyboard

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseAuthClientTest {
    private val client = SupabaseAuthClient("https://example.supabase.co", "publishable-test-key")

    @Test fun parsesSessionWithoutVerifiedEmailFields() {
        val session = client.parseSession(JSONObject()
            .put("access_token", "access")
            .put("refresh_token", "refresh")
            .put("user", JSONObject().put("id", "uid-1").put("email", "person@example.com")))
        assertEquals("uid-1", session.userId)
        assertEquals("person@example.com", session.email)
        assertEquals("access", session.accessToken)
        assertEquals("refresh", session.refreshToken)
    }

    @Test fun signupWithoutSessionIsReportedAsConfigurationIssue() {
        val error = runCatching { client.parseSession(JSONObject().put("user", JSONObject().put("id", "uid-1")), signup = true) }.exceptionOrNull()
        assertTrue(error?.message?.contains("إعدادات Supabase") == true)
    }

    @Test fun loginWithoutSessionDoesNotSuggestEmailVerification() {
        val error = runCatching { client.parseSession(JSONObject().put("user", JSONObject().put("id", "uid-1"))) }.exceptionOrNull()
        assertTrue(error?.message?.contains("جلسة آمنة") == true)
    }
}
