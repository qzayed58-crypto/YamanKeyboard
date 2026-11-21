package com.yaman.keyboard.translate

enum class TranslationProvider { MYMEMORY, USER_API, ACKNOWLEDGEMENT_REQUIRED }

object TranslationProviderPolicy {
    /** MyMemory is used only when the user has not selected a validated API key. */
    fun provider(hasSelectedValidatedKey: Boolean, hasAcknowledgedFreeTier: Boolean): TranslationProvider = when {
        !hasSelectedValidatedKey -> TranslationProvider.MYMEMORY
        !hasAcknowledgedFreeTier -> TranslationProvider.ACKNOWLEDGEMENT_REQUIRED
        else -> TranslationProvider.USER_API
    }
}
