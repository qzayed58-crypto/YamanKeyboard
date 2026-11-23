package com.yaman.keyboard.voice

/** Exactly one local preference is active; the built-in Android recognizer remains the default. */
enum class VoiceTranscriptionProvider(val storedValue: String) {
    ANDROID("android"),
    GROQ("groq"),
    GEMINI("gemini"),
}

object VoiceTranscriptionProviderPolicy {
    const val PREFERENCE_KEY = "voice_transcription_provider_v1"

    fun fromStored(value: String?): VoiceTranscriptionProvider =
        VoiceTranscriptionProvider.values().firstOrNull { it.storedValue == value }
            ?: VoiceTranscriptionProvider.ANDROID

    fun canSelect(provider: VoiceTranscriptionProvider, hasSelectedKey: Boolean): Boolean =
        provider == VoiceTranscriptionProvider.ANDROID || hasSelectedKey

    fun isCloud(provider: VoiceTranscriptionProvider): Boolean =
        provider == VoiceTranscriptionProvider.GROQ || provider == VoiceTranscriptionProvider.GEMINI
}
