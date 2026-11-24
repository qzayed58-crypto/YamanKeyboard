package com.yaman.keyboard.translate

/** The user-selected remote provider for translation; exactly one value is persisted at a time. */
enum class TranslationApiProvider(
    val storedValue: String,
    val displayName: String,
    internal val keyFileName: String,
    internal val keyAlias: String,
    internal val keyAad: String,
) {
    GEMINI(
        storedValue = "gemini",
        displayName = "Gemini",
        keyFileName = "translation_api_keys.enc",
        keyAlias = "yaman_translation_api_keys_v1",
        keyAad = "com.yaman.keyboard.translation-keys.v1",
    ),
    GROQ(
        storedValue = "groq",
        displayName = "Groq",
        keyFileName = "translation_groq_api_keys_v1.enc",
        keyAlias = "yaman_translation_groq_api_keys_v1",
        keyAad = "com.yaman.keyboard.translation-groq-keys.v1",
    );

    companion object {
        const val PREFERENCE_KEY = "translation_api_provider"

        fun fromStored(value: String?): TranslationApiProvider =
            entries.firstOrNull { it.storedValue.equals(value, ignoreCase = true) } ?: GEMINI
    }
}
