package com.yaman.keyboard.voice

/** Only Android and Groq are available for voice transcription; Android remains the default. */
enum class VoiceTranscriptionProvider(val storedValue: String) {
    ANDROID("android"),
    GROQ("groq"),
}

object VoiceTranscriptionProviderPolicy {
    const val PREFERENCE_KEY = "voice_transcription_provider_v1"

    /** Any removed or unknown provider preference, including legacy Gemini, safely falls back to Android. */
    fun fromStored(value: String?): VoiceTranscriptionProvider =
        VoiceTranscriptionProvider.values().firstOrNull { it.storedValue == value }
            ?: VoiceTranscriptionProvider.ANDROID

    fun canSelect(provider: VoiceTranscriptionProvider, hasSelectedKey: Boolean): Boolean =
        provider == VoiceTranscriptionProvider.ANDROID ||
            (provider == VoiceTranscriptionProvider.GROQ && hasSelectedKey)

    fun isCloud(provider: VoiceTranscriptionProvider): Boolean =
        provider == VoiceTranscriptionProvider.GROQ
}
