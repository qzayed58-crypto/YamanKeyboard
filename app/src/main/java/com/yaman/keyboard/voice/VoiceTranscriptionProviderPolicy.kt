package com.yaman.keyboard.voice

/** Voice transcription providers supported by YamanKeyboard; Android remains the default. */
enum class VoiceTranscriptionProvider(val storedValue: String) {
    ANDROID("android"),
    GROQ("groq"),
    GEMINI("gemini"),
    CLOUDFLARE("cloudflare"),
    DEEPGRAM("deepgram"),
}

object VoiceTranscriptionProviderPolicy {
    const val PREFERENCE_KEY = "voice_transcription_provider_v1"

    /** المزوّدان المعروضان للمستخدم فقط. */
    val OFFERED = listOf(VoiceTranscriptionProvider.ANDROID, VoiceTranscriptionProvider.GROQ)

    /** Any removed or unknown provider preference safely falls back to Android. */
    fun fromStored(value: String?): VoiceTranscriptionProvider =
        OFFERED.firstOrNull { it.storedValue == value }
            ?: VoiceTranscriptionProvider.ANDROID

    fun canSelect(provider: VoiceTranscriptionProvider, hasSelectedKey: Boolean): Boolean =
        provider == VoiceTranscriptionProvider.ANDROID || hasSelectedKey

    fun isCloud(provider: VoiceTranscriptionProvider): Boolean =
        provider != VoiceTranscriptionProvider.ANDROID
}
