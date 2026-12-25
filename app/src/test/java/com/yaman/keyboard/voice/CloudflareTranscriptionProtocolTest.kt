package com.yaman.keyboard.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CloudflareTranscriptionProtocolTest {
    @Test fun parsesAccountIdAndApiToken() {
        val creds = CloudflareTranscriptionProtocol.parseCredentials("  acc123:tok_secret:extra  ")
        assertNotNull(creds)
        assertEquals("acc123", creds!!.accountId)
        assertEquals("tok_secret:extra", creds.apiToken)
    }

    @Test fun rejectsMalformedCredentials() {
        assertNull(CloudflareTranscriptionProtocol.parseCredentials(""))
        assertNull(CloudflareTranscriptionProtocol.parseCredentials("no-colon"))
        assertNull(CloudflareTranscriptionProtocol.parseCredentials(":token"))
        assertNull(CloudflareTranscriptionProtocol.parseCredentials("account:"))
        assertNull(CloudflareTranscriptionProtocol.parseCredentials("bad account:token"))
        assertNull(CloudflareTranscriptionProtocol.parseCredentials("bad/account:token"))
    }

    @Test fun buildsWorkersAiWhisperEndpoint() {
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/acc123/ai/run/@cf/openai/whisper",
            CloudflareTranscriptionProtocol.endpointFor("acc123"),
        )
    }

    @Test fun extractsTranscriptFromResultOrRoot() {
        assertEquals(
            "hello world",
            CloudflareTranscriptionProtocol.transcript("""{"result":{"text":"  hello world  "},"success":true}"""),
        )
        assertEquals(
            "fallback text",
            CloudflareTranscriptionProtocol.transcript("""{"text":"fallback text"}"""),
        )
        assertNull(CloudflareTranscriptionProtocol.transcript("""{"result":{"text":"   "}}"""))
        assertNull(CloudflareTranscriptionProtocol.transcript("not json"))
    }

    @Test fun mapsHttpErrorsClearly() {
        assertEquals("quota_exhausted", CloudflareTranscriptionProtocol.httpError(429))
        assertEquals("quota_exhausted", CloudflareTranscriptionProtocol.httpError(403, "neuron quota reached"))
        assertEquals("invalid_api_key", CloudflareTranscriptionProtocol.httpError(401))
        assertEquals("invalid_api_key", CloudflareTranscriptionProtocol.httpError(403, "unauthorized"))
        assertEquals("file_too_large", CloudflareTranscriptionProtocol.httpError(413))
        assertEquals("request_rejected", CloudflareTranscriptionProtocol.httpError(400))
        assertEquals("service_unavailable", CloudflareTranscriptionProtocol.httpError(500))
    }
}
