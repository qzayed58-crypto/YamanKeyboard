package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleSearchUrlPolicyTest {
    @Test fun blankOrMissingUrlKeepsGoogleAsTheDefault() {
        assertEquals(GoogleSearchUrlPolicy.DEFAULT_URL, GoogleSearchUrlPolicy.normalize(null))
        assertEquals(GoogleSearchUrlPolicy.DEFAULT_URL, GoogleSearchUrlPolicy.normalize("  "))
    }

    @Test fun defaultAndCustomDestinationsRemainWebViewCompatibleHttpUrls() {
        assertEquals("https://www.google.com/", GoogleSearchUrlPolicy.normalize(GoogleSearchUrlPolicy.DEFAULT_URL))
        assertEquals("https://gemini.google.com/", GoogleSearchUrlPolicy.normalize("gemini.google.com/"))
        assertEquals("https://chatgpt.com/", GoogleSearchUrlPolicy.normalize("https://chatgpt.com/"))
    }

    @Test fun customGeminiOrChatGptLinkIsNormalizedAndKept() {
        assertEquals("https://gemini.google.com/", GoogleSearchUrlPolicy.normalize("gemini.google.com/"))
        assertEquals("https://chatgpt.com/", GoogleSearchUrlPolicy.normalize("https://chatgpt.com/"))
        assertEquals("http://localhost:8080/", GoogleSearchUrlPolicy.normalize("http://localhost:8080/"))
    }

    @Test fun unsafeOrMalformedSchemesAreRejected() {
        assertNull(GoogleSearchUrlPolicy.normalize("javascript:alert(1)"))
        assertNull(GoogleSearchUrlPolicy.normalize("file:///etc/passwd"))
        assertNull(GoogleSearchUrlPolicy.normalize("https://"))
        assertNull(GoogleSearchUrlPolicy.normalize("https://user:password@example.com"))
    }

    @Test fun googleSearchAndCustomQueryTemplatesUseTheEnteredQuery() {
        assertEquals(
            "https://www.google.com/search?q=hello+world",
            GoogleSearchUrlPolicy.searchUrl(GoogleSearchUrlPolicy.DEFAULT_URL, "hello world"),
        )
        assertEquals(
            "https://example.com/search?q=hello+world",
            GoogleSearchUrlPolicy.searchUrl("https://example.com/search?q={query}", "hello world"),
        )
        assertEquals("https://chatgpt.com/", GoogleSearchUrlPolicy.searchUrl("https://chatgpt.com/", "hello"))
        assertEquals("https://gemini.google.com/", GoogleSearchUrlPolicy.searchUrl("https://gemini.google.com/", "hello"))
    }
}
