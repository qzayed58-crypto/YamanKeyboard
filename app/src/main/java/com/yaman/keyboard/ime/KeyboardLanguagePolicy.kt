package com.yaman.keyboard.ime

import kotlin.math.abs

/** Shared rules for the keyboard's enabled languages and both language-switch gestures. */
object KeyboardLanguagePolicy {
    const val MAX_ENABLED_LANGUAGES = 7
    private val upgradeDefaults = listOf(Lang.EN.id, Lang.AR.id)

    fun normalizeEnabled(
        requested: List<String>?,
        defaultLanguage: String,
        availableIds: List<String> = Lang.values().map { it.id },
    ): List<String> {
        val available = availableIds.distinct()
        if (available.isEmpty()) return emptyList()
        val safeDefault = defaultLanguage.takeIf { it in available } ?: available.first()
        val source = requested ?: upgradeDefaults
        val selected = source.filter { it in available }.distinct().take(MAX_ENABLED_LANGUAGES).toMutableList()
        if (selected.isEmpty()) selected += safeDefault
        if (safeDefault !in selected) {
            if (selected.size < MAX_ENABLED_LANGUAGES) selected += safeDefault
            else selected[selected.lastIndex] = safeDefault
        }
        return selected
    }

    fun normalizeDefault(
        requested: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.values().map { it.id },
    ): String = requested.takeIf { it in enabled && it in availableIds }
        ?: enabled.firstOrNull { it in availableIds }
        ?: availableIds.firstOrNull()
        ?: Lang.EN.id

    /** The default language must remain enabled; adding a language stops at seven. */
    fun toggleEnabled(
        enabled: List<String>,
        languageId: String,
        defaultLanguage: String,
        availableIds: List<String> = Lang.values().map { it.id },
    ): List<String> {
        val selected = normalizeEnabled(enabled, defaultLanguage, availableIds).toMutableList()
        if (languageId !in availableIds) return selected
        if (languageId in selected) {
            if (languageId != defaultLanguage && selected.size > 1) selected.remove(languageId)
        } else if (selected.size < MAX_ENABLED_LANGUAGES) {
            selected += languageId
        }
        return normalizeEnabled(selected, defaultLanguage, availableIds)
    }

    /** Cycle in the user's enabled order; a single selected language remains unchanged. */
    fun nextLanguage(
        currentLanguage: String,
        enabled: List<String>,
        availableIds: List<String> = Lang.values().map { it.id },
    ): String {
        val fallback = currentLanguage.takeIf { it in availableIds } ?: availableIds.firstOrNull() ?: Lang.EN.id
        val selected = normalizeEnabled(enabled, fallback, availableIds)
        if (selected.size <= 1) return selected.firstOrNull() ?: fallback
        val currentIndex = selected.indexOf(currentLanguage)
        return selected[(if (currentIndex < 0) 0 else currentIndex + 1) % selected.size]
    }

    fun shouldSwitchOnSpaceSwipe(distancePx: Float, thresholdPx: Float, enabled: Boolean): Boolean =
        enabled && abs(distancePx) >= thresholdPx.coerceAtLeast(0f)
}
