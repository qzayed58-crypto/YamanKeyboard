package com.yaman.keyboard.ime

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Only word-level aggregate statistics are ever placed in the network queue. */
object CommunitySuggestions {
    private const val PREFS = "yaman_community"
    private const val ENDPOINT = "https://yamankeyboard.vercel.app/api/suggestions"
    private const val MAX_QUEUE = 200
    private const val MAX_LOCAL_COUNT = 1000
    private const val MAX_CACHE = 80
    private const val MAX_CONTEXTS_PER_LANGUAGE = 12
    private const val MAX_BATCH_BYTES = 12 * 1024
    private const val BATCH_DELAY_MINUTES = 15L
    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
    private const val UPLOAD_WORK = "community_suggestions_upload"
    private const val DAILY_WORK = "community_suggestions_daily"
    private val inFlightLookups = mutableSetOf<String>()
    private val nameCache = mutableMapOf<String, Set<String>>()

    internal fun isSharingActive(communitySharing: Boolean, noticeShown: Boolean): Boolean =
        communitySharing && noticeShown

    /** Boolean distinguishes a successful empty lookup from a network failure. */
    fun sharingEnabled(context: Context): Boolean {
        val prefs = KeyboardPreferences.read(context)
        return isSharingActive(prefs.communitySharing, prefs.communityNoticeShown)
    }

    internal fun personalNames(context: Context, language: Lang): Set<String> = synchronized(nameCache) {
        nameCache.getOrPut(language.id) {
            runCatching {
                val root = JSONObject(context.assets.open("community_person_names.json").bufferedReader().use { it.readText() })
                val names = root.optJSONArray(language.id) ?: JSONArray()
                (0 until names.length()).mapNotNull { names.optString(it).takeIf(String::isNotBlank) }
                    .map { normalizeName(it, language) }.toSet()
            }.getOrDefault(emptySet())
        }
    }

    private fun normalizeName(word: String, language: Lang): String {
        val normalized = Normalizer.normalize(word.trim(), Normalizer.Form.NFKC)
        if (language == Lang.EN) return normalized.lowercase(Locale.ROOT)
        return normalized.replace(Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]"), "")
            .replace(Regex("[أإآٱ]"), "ا").replace("ى", "ي").replace("ؤ", "و").replace("ئ", "ي").replace("ة", "ه")
    }

    fun safeWord(word: String, language: Lang, vocabulary: Set<String>, personalNames: Set<String> = emptySet()): Boolean {
        if (word.isEmpty() || word.codePointCount(0, word.length) > (if (language == Lang.EN) 24 else 32)) return false
        if (language == Lang.AR && personalNames.isEmpty()) return false
        if (normalizeName(word, language) in personalNames) return false
        return if (language == Lang.EN) {
            word == word.lowercase(Locale.ROOT) && word.matches(Regex("[a-z]{1,24}")) && word in vocabulary
        } else {
            val chars = word.toCharArray()
            val isArabicLetter: (Char) -> Boolean = { c ->
                c in '\u0621'..'\u063A' || c in '\u0641'..'\u064A' || c in '\u066E'..'\u06D3' ||
                    c in '\u06FA'..'\u06FC' || c in '\u0750'..'\u077F' || c in '\u08A0'..'\u08FF'
            }
            val isArabicMark: (Char) -> Boolean = { c ->
                c in '\u064B'..'\u065F' || c == '\u0670' || c in '\u06D6'..'\u06ED'
            }
            isArabicLetter(chars.first()) && chars.all { isArabicLetter(it) || isArabicMark(it) }
        }
    }

    /** Keep the complete filtered English context; Arabic context is limited to its last ten words. */
    fun safeCue(beforeWord: String, language: Lang, vocabulary: Set<String>, personalNames: Set<String> = emptySet()): String? {
        val trimmed = beforeWord.trimEnd()
        if (trimmed.isEmpty()) return null
        val allTokens = trimmed.split(Regex("\\s+"))
        val tokens = if (language == Lang.AR) allTokens.takeLast(10) else allTokens.map { it.lowercase(Locale.ROOT) }
        if (tokens.isEmpty() || !safeContext(tokens.joinToString(" "), language, vocabulary, personalNames)) return null
        return tokens.joinToString(" ")
    }

    internal fun safeContext(context: String, language: Lang, vocabulary: Set<String>, personalNames: Set<String> = emptySet()): Boolean {
        if (context.isBlank() || context != context.trim()) return false
        val tokens = context.split(' ')
        if (tokens.any(String::isEmpty) || (language == Lang.AR && tokens.size > 10)) return false
        return tokens.all { safeWord(it, language, vocabulary, personalNames) }
    }

    internal fun safeEmojiCue(
        cue: String,
        mode: EmojiContextMode,
        language: Lang,
        vocabulary: Set<String>,
        personalNames: Set<String> = emptySet(),
    ): Boolean {
        val tokens = cue.trim().split(Regex("\\s+"))
        if (mode == EmojiContextMode.TRIGGER && language == Lang.EN) {
            val prefix = tokens.singleOrNull() ?: return false
            return prefix.matches(Regex("[a-z]{2,24}")) && vocabulary.any { it.startsWith(prefix) }
        }
        val count = if (mode == EmojiContextMode.TRIGGER) tokens.size == 1 else tokens.isNotEmpty() &&
            (language != Lang.AR || tokens.size <= 10)
        return count && tokens.all { safeWord(it, language, vocabulary, personalNames) } &&
            (mode != EmojiContextMode.TRIGGER || cue.codePointCount(0, cue.length) >= 2)
    }

    fun safeEmoji(value: String): Boolean = EmojiContextSuggestions.isEligibleEmoji(value)

    fun enable(context: Context) {
        if (!sharingEnabled(context)) return
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<CommunityUploadWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, periodic)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hasQueuedWords = runCatching { JSONObject(prefs.getString("queue", "{}") ?: "{}").length() > 0 }.getOrDefault(false)
        val hasQueuedEmojis = runCatching { JSONObject(prefs.getString("emoji_queue", "{}") ?: "{}").length() > 0 }.getOrDefault(false)
        if (hasQueuedWords || hasQueuedEmojis) {
            scheduleBatch(context, BATCH_DELAY_MINUTES, ExistingWorkPolicy.KEEP)
        }
    }

    fun enqueue(
        context: Context,
        language: Lang,
        cue: String,
        next: String,
        vocabulary: Set<String>,
        personalNames: Set<String> = emptySet(),
    ) {
        val canonicalCue = cue.trim().split(Regex("\\s+")).joinToString(" ")
        if (!safeContext(canonicalCue, language, vocabulary, personalNames) ||
            !safeWord(next, language, vocabulary, personalNames)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var wasEmpty = false
        synchronized(this) {
            if (!sharingEnabled(context)) return
            val entries = runCatching { JSONObject(prefs.getString("queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
            wasEmpty = entries.length() == 0
            val key = "${language.id}|$canonicalCue|$next"
            entries.put(key, (entries.optInt(key, 0) + 1).coerceAtMost(MAX_LOCAL_COUNT))
            while (entries.length() > MAX_QUEUE) entries.remove(entries.keys().asSequence().first())
            prefs.edit().putString("queue", entries.toString()).apply()
        }
        // One delayed work item batches contributions instead of creating a request per typed word.
        if (wasEmpty) scheduleBatch(context, BATCH_DELAY_MINUTES, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    internal fun enqueueEmoji(
        context: Context,
        language: Lang,
        mode: EmojiContextMode,
        cue: String,
        emoji: String,
        vocabulary: Set<String>,
        personalNames: Set<String> = emptySet(),
    ) {
        val canonicalCue = cue.trim().split(Regex("\\s+")).joinToString(" ")
        if (!safeEmojiCue(canonicalCue, mode, language, vocabulary, personalNames) || !safeEmoji(emoji)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var wasEmpty = false
        synchronized(this) {
            if (!sharingEnabled(context)) return
            val entries = runCatching { JSONObject(prefs.getString("emoji_queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
            wasEmpty = entries.length() == 0
            val key = "${mode.id}|${language.id}|$canonicalCue|$emoji"
            entries.put(key, (entries.optInt(key, 0) + 1).coerceAtMost(MAX_LOCAL_COUNT))
            while (entries.length() > MAX_QUEUE) entries.remove(entries.keys().asSequence().first())
            prefs.edit().putString("emoji_queue", entries.toString()).apply()
        }
        if (wasEmpty) scheduleBatch(context, BATCH_DELAY_MINUTES, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private fun scheduleBatch(context: Context, delayMinutes: Long, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<CommunityUploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UPLOAD_WORK, policy, request)
    }

    fun clear(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this) { prefs.edit().remove("queue").remove("cache").remove("emoji_queue").remove("emoji_cache").apply() }
        WorkManager.getInstance(context).cancelUniqueWork(UPLOAD_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(DAILY_WORK)
    }

    internal fun fitsBatch(action: String, language: String, items: JSONArray, next: JSONObject, mode: String? = null): Boolean {
        val combined = JSONArray()
        for (index in 0 until items.length()) combined.put(items.get(index))
        combined.put(next)
        val request = JSONObject().put("action", action).put("language", language).put("items", combined)
        if (mode != null) request.put("mode", mode)
        return request.toString().toByteArray(Charsets.UTF_8).size <= MAX_BATCH_BYTES
    }

    fun lookup(
        context: Context,
        language: Lang,
        cue: String,
        vocabulary: Set<String>,
        personalNames: Set<String> = emptySet(),
        callback: (List<String>, Boolean) -> Unit,
    ) {
        if (!sharingEnabled(context) || !safeContext(cue, language, vocabulary, personalNames)) {
            callback(emptyList(), false)
            return
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "${language.id}|$cue"
        var cachedWords: List<String>? = null
        var shouldStart = false
        synchronized(this) {
            val cache = runCatching { JSONObject(prefs.getString("cache", "{}") ?: "{}") }.getOrDefault(JSONObject())
            val cached = cache.optJSONObject(key)
            if (cached != null && System.currentTimeMillis() - cached.optLong("at", 0L) < CACHE_TTL_MS) {
                cachedWords = runCatching {
                    val array = cached.getJSONArray("words")
                    (0 until array.length()).map { array.getString(it) }
                }.getOrDefault(emptyList())
            } else {
                shouldStart = inFlightLookups.add(key)
            }
        }
        if (cachedWords != null) {
            callback(cachedWords!!, true)
            return
        }
        if (!shouldStart) return

        Thread {
            val result = request(JSONObject().put("action", "lookup").put("language", language.id).put("context", cue))
            val words = runCatching {
                val array = result?.getJSONArray("suggestions") ?: JSONArray()
                (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optString("word") }
                    .filter { safeWord(it, language, vocabulary, personalNames) }.distinct().take(5)
            }.getOrDefault(emptyList())
            synchronized(this) {
                inFlightLookups.remove(key)
                if (result != null && sharingEnabled(context)) {
                    val cache = runCatching { JSONObject(prefs.getString("cache", "{}") ?: "{}") }.getOrDefault(JSONObject())
                    cache.put(key, JSONObject().put("at", System.currentTimeMillis()).put("words", JSONArray(words)))
                    while (cache.length() > MAX_CACHE) cache.remove(cache.keys().asSequence().first())
                    prefs.edit().putString("cache", cache.toString()).apply()
                }
            }
            if (sharingEnabled(context)) callback(words, result != null)
        }.start()
    }

    internal fun lookupEmoji(
        context: Context,
        language: Lang,
        mode: EmojiContextMode,
        cue: String,
        vocabulary: Set<String>,
        personalNames: Set<String> = emptySet(),
        callback: (List<String>, Boolean) -> Unit,
    ) {
        val canonicalCue = cue.trim().split(Regex("\\s+")).joinToString(" ")
        if (!sharingEnabled(context) || !safeEmojiCue(canonicalCue, mode, language, vocabulary, personalNames)) {
            callback(emptyList(), false)
            return
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "${mode.id}|${language.id}|$canonicalCue"
        var cachedEmojis: List<String>? = null
        var shouldStart = false
        synchronized(this) {
            val cache = runCatching { JSONObject(prefs.getString("emoji_cache", "{}") ?: "{}") }.getOrDefault(JSONObject())
            val cached = cache.optJSONObject(key)
            if (cached != null && System.currentTimeMillis() - cached.optLong("at", 0L) < CACHE_TTL_MS) {
                cachedEmojis = runCatching {
                    val array = cached.getJSONArray("emojis")
                    (0 until array.length()).map { array.getString(it) }
                }.getOrDefault(emptyList())
            } else shouldStart = inFlightLookups.add("emoji|$key")
        }
        if (cachedEmojis != null) {
            callback(cachedEmojis!!, true)
            return
        }
        if (!shouldStart) return
        Thread {
            val result = request(JSONObject().put("action", "lookup_emoji").put("language", language.id)
                .put("mode", mode.id).put("context", canonicalCue))
            val emojis = runCatching {
                val array = result?.getJSONArray("suggestions") ?: JSONArray()
                (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optString("emoji") }
                    .filter(::safeEmoji).distinct().take(5)
            }.getOrDefault(emptyList())
            synchronized(this) {
                inFlightLookups.remove("emoji|$key")
                if (result != null && sharingEnabled(context)) {
                    val cache = runCatching { JSONObject(prefs.getString("emoji_cache", "{}") ?: "{}") }.getOrDefault(JSONObject())
                    cache.put(key, JSONObject().put("at", System.currentTimeMillis()).put("emojis", JSONArray(emojis)))
                    while (cache.length() > MAX_CACHE) cache.remove(cache.keys().asSequence().first())
                    prefs.edit().putString("emoji_cache", cache.toString()).apply()
                }
            }
            if (sharingEnabled(context)) callback(emojis, result != null)
        }.start()
    }

    internal fun request(payload: JSONObject): JSONObject? = runCatching {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 12000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) return@runCatching null
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}

class CommunityUploadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!CommunitySuggestions.sharingEnabled(applicationContext)) {
            CommunitySuggestions.clear(applicationContext)
            return Result.success()
        }
        val prefs = applicationContext.getSharedPreferences("yaman_community", Context.MODE_PRIVATE)
        val data = synchronized(CommunitySuggestions) {
            runCatching { JSONObject(prefs.getString("queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
        }
        val hasQueuedEmojis = synchronized(CommunitySuggestions) {
            runCatching { JSONObject(prefs.getString("emoji_queue", "{}") ?: "{}").length() > 0 }.getOrDefault(false)
        }
        if (data.length() == 0 && !hasQueuedEmojis) return Result.success()

        val pendingKeys = data.keys().asSequence().toList()
        val validKeys = linkedMapOf("ar" to mutableListOf<String>(), "en" to mutableListOf<String>())
        val sentCounts = mutableMapOf<String, Int>()
        val invalidKeys = mutableSetOf<String>()
        val successfulKeys = mutableSetOf<String>()
        val selectedContexts = linkedMapOf("ar" to mutableSetOf<String>(), "en" to mutableSetOf<String>())
        val itemsByLanguage = linkedMapOf("ar" to JSONArray(), "en" to JSONArray())
        val english = englishVocabulary(applicationContext)
        val namesByLanguage = mapOf(
            "ar" to CommunitySuggestions.personalNames(applicationContext, Lang.AR),
            "en" to CommunitySuggestions.personalNames(applicationContext, Lang.EN),
        )
        for (key in pendingKeys) {
            val parts = key.split('|', limit = 3)
            if (parts.size != 3 || parts[0] !in validKeys) {
                data.remove(key)
                invalidKeys += key
                continue
            }
            val language = if (parts[0] == "ar") Lang.AR else Lang.EN
            val vocabulary = if (language == Lang.EN) english else emptySet()
            val personalNames = namesByLanguage.getValue(parts[0])
            val safe = CommunitySuggestions.safeContext(parts[1], language, vocabulary, personalNames) &&
                CommunitySuggestions.safeWord(parts[2], language, vocabulary, personalNames)
            if (!safe) {
                data.remove(key)
                invalidKeys += key
                continue
            }
            val id = parts[0]
            val contexts = selectedContexts.getValue(id)
            val keysForLanguage = validKeys.getValue(id)
            val items = itemsByLanguage.getValue(id)
            if (items.length() >= 64 || (parts[1] !in contexts && contexts.size >= 12)) continue
            val count = data.optInt(key, 1).coerceIn(1, 100)
            val item = JSONObject()
                .put("context", parts[1])
                .put("next", parts[2])
                .put("count", count)
            if (!CommunitySuggestions.fitsBatch("contribute", id, items, item)) {
                if (items.length() == 0) { data.remove(key); invalidKeys += key }
                continue
            }
            contexts.add(parts[1])
            items.put(item)
            keysForLanguage += key
            sentCounts[key] = count
        }

        var failed = false
        for (language in listOf("ar", "en")) {
            val items = itemsByLanguage.getValue(language)
            if (items.length() == 0) continue
            val result = CommunitySuggestions.request(JSONObject()
                .put("action", "contribute")
                .put("language", language)
                .put("items", items))
            if (result == null) {
                failed = true
            } else {
                successfulKeys.addAll(validKeys.getValue(language))
            }
        }

        var queueRemains = false
        synchronized(CommunitySuggestions) {
            if (!CommunitySuggestions.sharingEnabled(applicationContext)) {
                prefs.edit().remove("queue").remove("cache").remove("emoji_queue").remove("emoji_cache").apply()
                return Result.success()
            }
            val latest = runCatching { JSONObject(prefs.getString("queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
            invalidKeys.forEach(latest::remove)
            for (key in successfulKeys) {
                val remaining = latest.optInt(key, 0) - (sentCounts[key] ?: 0)
                if (remaining > 0) latest.put(key, remaining) else latest.remove(key)
            }
            prefs.edit().putString("queue", latest.toString()).apply()
            queueRemains = latest.length() > 0
        }
        val emojiQueueNeedsRetry = uploadEmojiQueue()
        if (failed || queueRemains || emojiQueueNeedsRetry) return Result.retry()
        return Result.success()
    }

    /** A separate aggregate queue keeps cue-to-emoji data distinct from word transitions. */
    private fun uploadEmojiQueue(): Boolean {
        if (!CommunitySuggestions.sharingEnabled(applicationContext)) return false
        val prefs = applicationContext.getSharedPreferences("yaman_community", Context.MODE_PRIVATE)
        val data = synchronized(CommunitySuggestions) {
            runCatching { JSONObject(prefs.getString("emoji_queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
        }
        if (data.length() == 0) return false
        val batchIds = listOf("ar|trigger", "ar|next", "en|trigger", "en|next")
        val contexts = batchIds.associateWith { mutableSetOf<String>() }
        val items = batchIds.associateWith { JSONArray() }
        val keys = batchIds.associateWith { mutableListOf<String>() }
        val sentCounts = mutableMapOf<String, Int>()
        val invalidKeys = mutableSetOf<String>()
        val successfulKeys = mutableSetOf<String>()
        val english = englishVocabulary(applicationContext)
        val namesByLanguage = mapOf(
            "ar" to CommunitySuggestions.personalNames(applicationContext, Lang.AR),
            "en" to CommunitySuggestions.personalNames(applicationContext, Lang.EN),
        )

        data.keys().asSequence().toList().forEach { key ->
            val parts = key.split('|', limit = 4)
            if (parts.size != 4 || parts[0] !in setOf("trigger", "next") || parts[1] !in setOf("ar", "en")) {
                data.remove(key); invalidKeys += key; return@forEach
            }
            val mode = if (parts[0] == "trigger") EmojiContextMode.TRIGGER else EmojiContextMode.NEXT
            val language = if (parts[1] == "ar") Lang.AR else Lang.EN
            val vocabulary = if (language == Lang.EN) english else emptySet()
            val personalNames = namesByLanguage.getValue(parts[1])
            if (!CommunitySuggestions.safeEmojiCue(parts[2], mode, language, vocabulary, personalNames) || !CommunitySuggestions.safeEmoji(parts[3])) {
                data.remove(key); invalidKeys += key; return@forEach
            }
            val batchId = "${parts[1]}|${parts[0]}"
            val batchItems = items.getValue(batchId)
            val batchContexts = contexts.getValue(batchId)
            if (batchItems.length() >= 64 || (parts[2] !in batchContexts && batchContexts.size >= 12)) return@forEach
            val count = data.optInt(key, 1).coerceIn(1, 100)
            val item = JSONObject().put("context", parts[2]).put("emoji", parts[3]).put("count", count)
            if (!CommunitySuggestions.fitsBatch("contribute_emoji", language.id, batchItems, item, mode.id)) {
                if (batchItems.length() == 0) { data.remove(key); invalidKeys += key }
                return@forEach
            }
            batchContexts += parts[2]
            batchItems.put(item)
            keys.getValue(batchId) += key
            sentCounts[key] = count
        }

        var failed = false
        for (batchId in batchIds) {
            val batchItems = items.getValue(batchId)
            if (batchItems.length() == 0) continue
            val (language, mode) = batchId.split('|')
            val result = CommunitySuggestions.request(JSONObject().put("action", "contribute_emoji")
                .put("language", language).put("mode", mode).put("items", batchItems))
            if (result == null) failed = true else successfulKeys.addAll(keys.getValue(batchId))
        }

        var remains: Boolean
        synchronized(CommunitySuggestions) {
            if (!CommunitySuggestions.sharingEnabled(applicationContext)) {
                prefs.edit().remove("queue").remove("cache").remove("emoji_queue").remove("emoji_cache").apply()
                return false
            }
            val latest = runCatching { JSONObject(prefs.getString("emoji_queue", "{}") ?: "{}") }.getOrDefault(JSONObject())
            invalidKeys.forEach(latest::remove)
            successfulKeys.forEach { key ->
                val left = latest.optInt(key, 0) - (sentCounts[key] ?: 0)
                if (left > 0) latest.put(key, left) else latest.remove(key)
            }
            prefs.edit().putString("emoji_queue", latest.toString()).apply()
            remains = latest.length() > 0
        }
        return failed || remains
    }
}

internal fun englishVocabulary(context: Context): Set<String> = runCatching {
    val personalNames = CommunitySuggestions.personalNames(context, Lang.EN)
    if (personalNames.isEmpty()) return@runCatching emptySet()
    context.assets.open("community_english_words.json").bufferedReader().use { reader ->
        val array = JSONArray(reader.readText())
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { word ->
            word.matches(Regex("[a-z]{1,24}")) && word !in personalNames
        } }.toSet()
    }
}.getOrDefault(emptySet())
