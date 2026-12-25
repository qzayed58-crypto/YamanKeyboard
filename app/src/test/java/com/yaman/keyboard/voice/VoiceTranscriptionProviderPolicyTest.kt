package com.yaman.keyboard.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTranscriptionProviderPolicyTest {
    @Test fun missingOrUnknownPreferenceDefaultsToAndroid() {
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored(null))
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored("unknown"))
    }

    @Test fun allFiveProvidersAreAvailableAndEachSavedChoiceResolvesToItsProvider() {
        val savedValues = VoiceTranscriptionProvider.values().map { it.storedValue }
        assertEquals(listOf("android", "groq", "gemini", "cloudflare", "deepgram"), savedValues)
        assertEquals(savedValues.size, savedValues.toSet().size)
        VoiceTranscriptionProvider.values().forEach { provider ->
            assertEquals(provider, VoiceTranscriptionProviderPolicy.fromStored(provider.storedValue))
        }
    }

    @Test fun allCloudProvidersRequireAUserSelectedKey() {
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.ANDROID, false))
        listOf(
            VoiceTranscriptionProvider.GROQ,
            VoiceTranscriptionProvider.GEMINI,
            VoiceTranscriptionProvider.CLOUDFLARE,
            VoiceTranscriptionProvider.DEEPGRAM,
        ).forEach { provider ->
            assertFalse("$provider should require a selected key", VoiceTranscriptionProviderPolicy.canSelect(provider, false))
            assertTrue("$provider should be selectable with a selected key", VoiceTranscriptionProviderPolicy.canSelect(provider, true))
        }
    }

    @Test fun onlyNonAndroidProvidersAreCloudProviders() {
        assertFalse(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.ANDROID))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.GROQ))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.GEMINI))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.CLOUDFLARE))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.DEEPGRAM))
    }
}
