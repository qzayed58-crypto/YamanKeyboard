package com.yaman.keyboard.ime

internal data class EnabledLanguagePopupItem(val id: String, val label: String)

internal fun enabledLanguagePopupItems(
    enabledLanguageIds: List<String>,
    systemLanguage: String?,
): List<EnabledLanguagePopupItem> {
    val uiLanguage = if (systemLanguage.orEmpty().startsWith("ar", ignoreCase = true)) "ar" else "en"
    return enabledLanguageIds.mapNotNull { id ->
        Lang.values().firstOrNull { it.id == id }?.let { language ->
            EnabledLanguagePopupItem(language.id, language.displayNameFor(uiLanguage))
        }
    }
}
