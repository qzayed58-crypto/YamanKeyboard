package com.yaman.keyboard.ime

/**
 * Coordinates background suggestion-engine loads so a finished load is never
 * silently thrown away.
 *
 * The previous scheme bumped a generation counter on EVERY load request,
 * including the redundant request fired at first keyboard show while the
 * service-creation load was still running. The in-flight warmup and full
 * engine were then discarded on the main thread for being "stale", forcing a
 * complete second load; if that second load's install check also failed
 * (enabled-language set changed mid-load) or a pass threw outside its inner
 * try/catch, no further pass was ever scheduled and suggestions stayed empty
 * for the life of the service.
 *
 * This gate instead:
 * - coalesces a redundant request for the same enabled set into the running
 *   load (no invalidation),
 * - queues exactly one follow-up pass when the enabled set or a priority
 *   language actually changes mid-load,
 * - always installs a finished engine (a partial engine beats none; the
 *   caller queues a reload when the enabled set moved on), and
 * - can be reset after a failure so the load state can never wedge shut.
 */
internal class SuggestionEngineLoadGate {
    internal enum class RequestOutcome { START, COALESCED, RELOAD_QUEUED }

    internal data class Pass(
        val enabledLanguageIds: Set<String>,
        val priorityLanguageIds: List<String>,
    )

    private var inProgress = false
    private var reloadQueued = false
    private var activeEnabledLanguageIds: Set<String> = emptySet()
    private val pendingPriorityLanguageIds = mutableListOf<String>()

    @Synchronized
    fun request(enabledLanguageIds: Set<String>, priorityLanguageIds: List<String>): RequestOutcome {
        pendingPriorityLanguageIds.addAll(
            priorityLanguageIds.filter { it !in pendingPriorityLanguageIds },
        )
        if (!inProgress) {
            inProgress = true
            activeEnabledLanguageIds = enabledLanguageIds
            return RequestOutcome.START
        }
        if (priorityLanguageIds.isEmpty() && enabledLanguageIds == activeEnabledLanguageIds) {
            return RequestOutcome.COALESCED
        }
        reloadQueued = true
        return RequestOutcome.RELOAD_QUEUED
    }

    /** Starts one load pass with the freshest enabled set and queued priority languages. */
    @Synchronized
    fun beginPass(currentEnabledLanguageIds: Set<String>): Pass {
        reloadQueued = false
        activeEnabledLanguageIds = currentEnabledLanguageIds
        val priority = pendingPriorityLanguageIds.toList()
        pendingPriorityLanguageIds.clear()
        return Pass(currentEnabledLanguageIds, priority)
    }

    /** Returns true when another pass must run; otherwise the gate is idle again. */
    @Synchronized
    fun finishPass(): Boolean {
        if (reloadQueued) {
            reloadQueued = false
            return true
        }
        inProgress = false
        return false
    }

    /** Failure escape hatch: never leave the gate believing a load is running. */
    @Synchronized
    fun abort() {
        inProgress = false
        reloadQueued = false
    }

    @Synchronized
    fun isInProgress(): Boolean = inProgress

    companion object {
        /**
         * A finished engine is always installed; this only decides whether a
         * follow-up reload is needed because the enabled set moved on while
         * it was loading.
         */
        fun reloadNeededAfterInstall(
            passEnabledLanguageIds: Set<String>,
            currentEnabledLanguageIds: Set<String>,
        ): Boolean = passEnabledLanguageIds != currentEnabledLanguageIds
    }
}
