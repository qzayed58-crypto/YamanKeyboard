package com.yaman.keyboard.translate

enum class TranslationProvider {
    MYMEMORY,
    GEMINI_API,
    GROQ_API,
    ACKNOWLEDGEMENT_REQUIRED,
}

object TranslationProviderPolicy {
    /**
     * Uses only the selected API provider and its selected key. MyMemory remains the existing
     * no-key path; provider errors never fall through to Gemini, Groq, or another remote service.
     */
    fun provider(
        selectedApiProvider: TranslationApiProvider,
        hasSelectedKey: Boolean,
        hasAcknowledgedGeminiFreeTier: Boolean,
    ): TranslationProvider = when {
        !hasSelectedKey -> TranslationProvider.MYMEMORY
        selectedApiProvider == TranslationApiProvider.GEMINI && !hasAcknowledgedGeminiFreeTier ->
            TranslationProvider.ACKNOWLEDGEMENT_REQUIRED
        selectedApiProvider == TranslationApiProvider.GEMINI -> TranslationProvider.GEMINI_API
        else -> TranslationProvider.GROQ_API
    }
}
