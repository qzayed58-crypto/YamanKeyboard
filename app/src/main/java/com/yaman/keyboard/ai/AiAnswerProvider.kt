package com.yaman.keyboard.ai

/** AI answer providers are independent from voice transcription providers. */
enum class AiAnswerProvider(
    val storedValue: String,
    val displayName: String,
    internal val keyFileName: String,
    internal val keyAlias: String,
    internal val keyAad: String,
) {
    GEMINI(
        storedValue = "gemini",
        displayName = "Gemini",
        keyFileName = "ai_api_keys.enc",
        keyAlias = "yaman_ai_api_keys_v1",
        keyAad = "com.yaman.keyboard.ai-api-keys.v1",
    ),
    GEMINI_SEARCH(
        storedValue = "gemini_search",
        displayName = "Gemini + Search",
        keyFileName = "ai_api_keys.enc",
        keyAlias = "yaman_ai_api_keys_v1",
        keyAad = "com.yaman.keyboard.ai-api-keys.v1",
    ),
    GROQ(
        storedValue = "groq",
        displayName = "Groq",
        keyFileName = "ai_groq_api_keys_v1.enc",
        keyAlias = "yaman_ai_groq_api_keys_v1",
        keyAad = "com.yaman.keyboard.ai-groq-api-keys.v1",
    );

    companion object {
        const val PREFERENCE_KEY = "ai_answer_provider"

        fun fromStored(value: String?): AiAnswerProvider =
            entries.firstOrNull { it.storedValue.equals(value, ignoreCase = true) } ?: GEMINI
    }
}
