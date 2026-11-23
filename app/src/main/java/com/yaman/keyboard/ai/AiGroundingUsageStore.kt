package com.yaman.keyboard.ai

import android.content.Context
import java.time.Instant
import java.time.ZoneId

/** Device-local guard for the 500 RPD Free Tier grounding allowance. It cannot see other apps' usage. */
internal class AiGroundingUsageStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val lock = Any()

    fun reservePrompt(nowMillis: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val day = pacificDay(nowMillis)
        val sameDay = preferences.getString(DAY_KEY, null) == day
        val used = if (sameDay) preferences.getInt(PROMPTS_KEY, 0) else 0
        if (!AiGroundingQuotaPolicy.canReserve(used)) return@synchronized false
        preferences.edit().putString(DAY_KEY, day).putInt(PROMPTS_KEY, used + 1)
            .putInt(QUERIES_KEY, if (sameDay) preferences.getInt(QUERIES_KEY, 0) else 0).apply()
        true
    }

    /** Treat a provider quota response as exhausted for today, avoiding repeated retry requests. */
    fun markProviderQuotaReached(nowMillis: Long = System.currentTimeMillis()) = synchronized(lock) {
        preferences.edit()
            .putString(DAY_KEY, pacificDay(nowMillis))
            .putInt(PROMPTS_KEY, AiGroundingQuotaPolicy.DAILY_PROMPT_LIMIT)
            .apply()
    }

    fun recordSearchQueries(count: Int, nowMillis: Long = System.currentTimeMillis()) = synchronized(lock) {
        if (count <= 0) return@synchronized
        val day = pacificDay(nowMillis)
        val current = if (preferences.getString(DAY_KEY, null) == day) preferences.getInt(QUERIES_KEY, 0) else 0
        preferences.edit().putString(DAY_KEY, day).putInt(QUERIES_KEY, current + count).apply()
    }

    fun usage(nowMillis: Long = System.currentTimeMillis()): Pair<Int, Int> = synchronized(lock) {
        if (preferences.getString(DAY_KEY, null) != pacificDay(nowMillis)) return@synchronized 0 to 0
        preferences.getInt(PROMPTS_KEY, 0) to preferences.getInt(QUERIES_KEY, 0)
    }

    private fun pacificDay(nowMillis: Long): String =
        Instant.ofEpochMilli(nowMillis).atZone(RESET_ZONE).toLocalDate().toString()

    companion object {
        private const val FILE = "yaman_ai_grounding_usage_v1"
        private const val DAY_KEY = "quota_day_pacific"
        private const val PROMPTS_KEY = "grounded_prompts"
        private const val QUERIES_KEY = "actual_search_queries"
        private val RESET_ZONE = ZoneId.of("America/Los_Angeles")
    }
}

internal object AiGroundingQuotaPolicy {
    const val DAILY_PROMPT_LIMIT = 500

    fun canReserve(promptsUsed: Int): Boolean = promptsUsed in 0 until DAILY_PROMPT_LIMIT
}
