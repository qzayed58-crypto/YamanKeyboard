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
    private const val BATCH_DELAY_MINUTES = 15L
    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
    private const val UPLOAD_WORK = "community_suggestions_upload"
    private const val DAILY_WORK = "community_suggestions_daily"
    private val inFlightLookups = mutableSetOf<String>()

    internal fun isSharingActive(communitySharing: Boolean, noticeShown: Boolean): Boolean =
        communitySharing && noticeShown

    /** Boolean distinguishes a successful empty lookup from a network failure. */
    fun sharingEnabled(context: Context): Boolean {
        val prefs = KeyboardPreferences.read(context)
        return isSharingActive(prefs.communitySharing, prefs.communityNoticeShown)
    }

    fun safeWord(word: String, language: Lang, vocabulary: Set<String>): Boolean {
        if (word.isEmpty() || word.codePointCount(0, word.length) > (if (language == Lang.EN) 24 else 32)) return false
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

    /** Return only the last one or two complete plain-word tokens; punctuation is never sent. */
    fun safeCue(beforeWord: String, language: Lang, vocabulary: Set<String>): String? {
        val trimmed = beforeWord.trimEnd()
        if (trimmed.isEmpty()) return null
        val tokens = trimmed.split(Regex("\\s+")).takeLast(2)
        if (tokens.isEmpty() || tokens.any { !safeWord(it, language, vocabulary) }) return null
        return tokens.joinToString(" ")
    }

    fun enable(context: Context) {
        if (!sharingEnabled(context)) return
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<CommunityUploadWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, periodic)
        val queued = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("queue", "{}") ?: "{}"
        if (runCatching { JSONObject(queued).length() }.getOrDefault(0) > 0) {
            scheduleBatch(context, BATCH_DELAY_MINUTES, ExistingWorkPolicy.KEEP)
        }
    }

    fun enqueue(context: Context, language: Lang, cue: String, next: String, vocabulary: Set<String>) {
        val canonicalCue = cue.trim().split(Regex("\\s+")).joinToString(" ")
        val tokens = canonicalCue.split(' ')
        if (tokens.size !in 1..2 || tokens.any { !safeWord(it, language, vocabulary) } || !safeWord(next, language, vocabulary)) return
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
        synchronized(this) { prefs.edit().remove("queue").remove("cache").apply() }
        WorkManager.getInstance(context).cancelUniqueWork(UPLOAD_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(DAILY_WORK)
    }

    fun lookup(
        context: Context,
        language: Lang,
        cue: String,
        vocabulary: Set<String>,
        callback: (List<String>, Boolean) -> Unit,
    ) {
        if (!sharingEnabled(context) || cue.split(' ').size !in 1..2 ||
            cue.split(' ').any { !safeWord(it, language, vocabulary) }) {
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
                    .filter { safeWord(it, language, vocabulary) }.distinct().take(5)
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
        if (data.length() == 0) return Result.success()

        val pendingKeys = data.keys().asSequence().toList()
        val validKeys = linkedMapOf("ar" to mutableListOf<String>(), "en" to mutableListOf<String>())
        val sentCounts = mutableMapOf<String, Int>()
        val invalidKeys = mutableSetOf<String>()
        val successfulKeys = mutableSetOf<String>()
        val selectedContexts = linkedMapOf("ar" to mutableSetOf<String>(), "en" to mutableSetOf<String>())
        val itemsByLanguage = linkedMapOf("ar" to JSONArray(), "en" to JSONArray())
        val english = englishVocabulary(applicationContext)
        for (key in pendingKeys) {
            val parts = key.split('|', limit = 3)
            if (parts.size != 3 || parts[0] !in validKeys) {
                data.remove(key)
                invalidKeys += key
                continue
            }
            val language = if (parts[0] == "ar") Lang.AR else Lang.EN
            val vocabulary = if (language == Lang.EN) english else emptySet()
            val cueWords = parts[1].split(' ')
            val safe = cueWords.size in 1..2 && cueWords.all { CommunitySuggestions.safeWord(it, language, vocabulary) } &&
                CommunitySuggestions.safeWord(parts[2], language, vocabulary)
            if (!safe) {
                data.remove(key)
                invalidKeys += key
                continue
            }
            val id = parts[0]
            val contexts = selectedContexts.getValue(id)
            val keysForLanguage = validKeys.getValue(id)
            if (itemsByLanguage.getValue(id).length() >= 64 || (parts[1] !in contexts && contexts.size >= 12)) continue
            contexts.add(parts[1])
            val count = data.optInt(key, 1).coerceIn(1, 100)
            itemsByLanguage.getValue(id).put(JSONObject()
                .put("context", parts[1])
                .put("next", parts[2])
                .put("count", count))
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
                prefs.edit().remove("queue").remove("cache").apply()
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
        if (failed || queueRemains) return Result.retry()
        return Result.success()
    }
}

internal fun englishVocabulary(context: Context): Set<String> = runCatching {
    context.assets.open("community_english_words.json").bufferedReader().use { reader ->
        val array = JSONArray(reader.readText())
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { word -> word.matches(Regex("[a-z]{1,24}")) } }.toSet()
    }
}.getOrDefault(emptySet())
