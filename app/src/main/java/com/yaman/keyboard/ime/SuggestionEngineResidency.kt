package com.yaman.keyboard.ime

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Process-wide, load-once residency for the suggestion engine.
 *
 * Product rule: once suggestions have loaded and appeared, they stay loaded
 * for the life of the process. They are never unloaded, discarded, or
 * reloaded because the keyboard hid/showed, an input session ended, the IME
 * service was recreated, a language was switched, disabled, or re-enabled,
 * or a setting changed. The engine therefore does NOT live in a
 * YamanIME instance field (service recreation used to reset it to null and
 * force a full asset reload); it lives here, in a process-wide holder that
 * service instances merely borrow.
 *
 * Installs are merge-only:
 * - the first real engine becomes resident and is never replaced;
 * - a later candidate only fills languages the resident lacks, or upgrades
 *   a language from warmup to complete (warmup Arabic pool -> full pool
 *   with next-words); a language already complete is never overwritten;
 * - a failed/fallback candidate (no real suggestions) can never overwrite
 *   a resident language, so a failed reload keeps the old engine serving;
 * - disabling a language keeps it resident (it is simply not served while
 *   disabled), so re-enabling is instant with no reload.
 *
 * The load gate and executors are process-wide too, so a recreated service
 * coalesces into the load already running instead of starting a duplicate,
 * and onDestroy must never shut them down. Nothing here evicts on memory
 * pressure: there is deliberately no trim/low-memory clearing. Only process
 * death (which no app can prevent) drops residency; the next process then
 * reloads automatically in the background from bundled local assets only —
 * no internet is ever involved.
 */
internal class SuggestionEngineResidency {
    @Volatile
    var engine: SuggestionEngine? = null
        private set

    @Volatile
    var dialectSuggestions: ArabicDialectSuggestions = ArabicDialectSuggestions.empty()
        private set

    @Volatile
    var dialectReady: Boolean = false
        private set

    private val completeLanguageIds = mutableSetOf<String>()

    /** Coalesces load requests across service instances; see SuggestionEngineLoadGate. */
    val loadGate = SuggestionEngineLoadGate()

    @Volatile
    var loadFailures: Int = 0

    @Volatile
    var lastLoadAttemptMs: Long = 0L

    val loadExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yaman-suggestion-engine-load").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    val priorityLanguageLoadExecutor: ExecutorService =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "yaman-priority-language-load").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
            }
        }

    /**
     * Merges [candidate] into the resident engine and returns the resident.
     * [completeLanguageIds] names languages this candidate loaded completely
     * (full load / single-language load), as opposed to warmup presence.
     */
    @Synchronized
    fun install(
        candidate: SuggestionEngine,
        completeLanguageIds: Set<String> = emptySet(),
    ): SuggestionEngine {
        val resident = engine
        if (resident == null) {
            engine = candidate
            this.completeLanguageIds += completeLanguageIds.filter { id ->
                candidate.hasLanguageSuggestions(Lang.fromId(id))
            }
            return candidate
        }
        if (candidate !== resident) {
            for (language in Lang.values()) {
                if (!candidate.hasLanguageSuggestions(language)) continue
                val upgradeToComplete =
                    language.id in completeLanguageIds && language.id !in this.completeLanguageIds
                if (upgradeToComplete || !resident.hasLanguageSuggestions(language)) {
                    resident.installLanguageFrom(candidate, language)
                }
            }
        }
        this.completeLanguageIds += completeLanguageIds.filter { id ->
            resident.hasLanguageSuggestions(Lang.fromId(id))
        }
        return resident
    }

    /** First real dialect corpus wins; an empty one never replaces it. */
    @Synchronized
    fun installDialect(corpus: ArabicDialectSuggestions): Boolean {
        if (dialectReady) return false
        if (corpus.phraseCount == 0) return false
        dialectSuggestions = corpus
        dialectReady = true
        return true
    }

    @Synchronized
    fun isComplete(languageId: String): Boolean = languageId in completeLanguageIds

    /** Enabled languages not yet completely resident; empty means never load again. */
    @Synchronized
    fun incompleteLanguageIds(enabledLanguageIds: Set<String>): List<String> {
        val resident = engine ?: return enabledLanguageIds.toList()
        return enabledLanguageIds.filter { id ->
            id !in completeLanguageIds ||
                !resident.hasLanguageSuggestions(Lang.fromId(id))
        }
    }

    fun isFullyResident(enabledLanguageIds: Set<String>): Boolean =
        engine != null &&
            incompleteLanguageIds(enabledLanguageIds).isEmpty() &&
            (Lang.AR.id !in enabledLanguageIds || dialectReady)

    companion object {
        /** The one resident engine for the whole process. */
        val shared = SuggestionEngineResidency()
    }
}
