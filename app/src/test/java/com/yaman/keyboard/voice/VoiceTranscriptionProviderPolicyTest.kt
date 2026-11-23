package com.yaman.keyboard.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTranscriptionProviderPolicyTest {
    @Test fun missingOrUnknownPreferenceKeepsTheCurrentAndroidRecognizerAsDefault() {
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored(null))
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored("unknown"))
    }

    @Test fun eachSavedChoiceResolvesToExactlyItsOwnProvider() {
        val savedValues = VoiceTranscriptionProvider.values().map { it.storedValue }
        assertEquals(3, savedValues.toSet().size)
        VoiceTranscriptionProvider.values().forEach { provider ->
            assertEquals(provider, VoiceTranscriptionProviderPolicy.fromStored(provider.storedValue))
        }
    }

    @Test fun cloudProvidersRequireAUserSelectedKeyWhileAndroidDoesNot() {
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.ANDROID, false))
        assertFalse(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GROQ, false))
        assertFalse(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GEMINI, false))
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GROQ, true))
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GEMINI, true))
    }

    @Test fun onlyGroqAndGeminiAreCloudProviders() {
        assertFalse(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.ANDROID))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.GROQ))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.GEMINI))
    }
}
