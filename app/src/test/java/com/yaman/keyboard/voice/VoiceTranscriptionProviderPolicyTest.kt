package com.yaman.keyboard.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTranscriptionProviderPolicyTest {
    @Test fun missingUnknownOrLegacyGeminiPreferenceDefaultsToAndroid() {
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored(null))
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored("unknown"))
        assertEquals(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProviderPolicy.fromStored("gemini"))
    }

    @Test fun onlyAndroidAndGroqAreAvailableAndEachSavedChoiceResolvesToItsProvider() {
        val savedValues = VoiceTranscriptionProvider.values().map { it.storedValue }
        assertEquals(listOf("android", "groq"), savedValues)
        assertEquals(savedValues.size, savedValues.toSet().size)
        VoiceTranscriptionProvider.values().forEach { provider ->
            assertEquals(provider, VoiceTranscriptionProviderPolicy.fromStored(provider.storedValue))
        }
    }

    @Test fun onlyGroqRequiresAUserSelectedKey() {
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.ANDROID, false))
        assertFalse(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GROQ, false))
        assertTrue(VoiceTranscriptionProviderPolicy.canSelect(VoiceTranscriptionProvider.GROQ, true))
    }

    @Test fun onlyGroqIsACloudProvider() {
        assertFalse(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.ANDROID))
        assertTrue(VoiceTranscriptionProviderPolicy.isCloud(VoiceTranscriptionProvider.GROQ))
    }
}
