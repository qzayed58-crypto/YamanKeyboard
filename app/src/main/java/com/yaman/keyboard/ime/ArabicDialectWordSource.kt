package com.yaman.keyboard.ime

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/** Downloads plain word lists into app-private storage; no dialect words are bundled in Android assets. */
internal object ArabicDialectWordSource {
    private const val PREFS = "yaman_arabic_dialect_words"
    private const val LAST_SUCCESS_KEY = "last_success_ms"
    private const val LAST_ATTEMPT_KEY = "last_attempt_ms"
    private const val CACHE_DIRECTORY = "arabic_dialect_words"
    private const val REFRESH_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val RETRY_INTERVAL_MS = 15L * 60 * 1000
    private const val MAX_FILE_BYTES = 256 * 1024
    private const val MIN_WORDS_PER_FILE = 100
    private const val MAX_WORDS_PER_FILE = 10_000
    private const val MAX_WORD_CODE_POINTS = 32
    private const val BASE_URL =
        "https://raw.githubusercontent.com/qzayed58-crypto/YamanKeyboard-Releases/main/dialect_words/"

    private val sources = listOf("najdi.txt", "hijazi.txt", "southern.txt", "eastern.txt")
    private val arabicWord = Regex("^[\\u0621-\\u063A\\u0641-\\u064A\\u066E-\\u06D3\\u06FA-\\u06FC\\u0750-\\u077F\\u08A0-\\u08FF]+$")

    /** Cached values are loaded immediately, even when offline or before the next refresh. */
    fun readCached(context: Context): List<String> {
        val directory = File(context.filesDir, CACHE_DIRECTORY)
        val unique = linkedSetOf<String>()
        sources.forEach { name ->
            val file = File(directory, name)
            if (file.isFile && file.length() <= MAX_FILE_BYTES) {
                val words = runCatching { parseWords(file.readText(StandardCharsets.UTF_8)) }
                    .getOrDefault(emptyList())
                if (words.size in MIN_WORDS_PER_FILE..MAX_WORDS_PER_FILE) words.forEach(unique::add)
            }
        }
        return unique.toList()
    }

    /** Downloads and atomically replaces each cache file only after all four lists validate. */
    fun refreshIfNeeded(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        fetchText: (String) -> String? = ::downloadText,
    ): Boolean {
        val directory = File(context.filesDir, CACHE_DIRECTORY)
        val haveAllFiles = sources.all { name -> isValidCacheFile(File(directory, name)) }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSuccess = prefs.getLong(LAST_SUCCESS_KEY, 0L)
        val lastAttempt = prefs.getLong(LAST_ATTEMPT_KEY, 0L)
        if (!needsRefresh(haveAllFiles, lastSuccess, nowMillis)) return false
        if (lastAttempt > 0L && nowMillis - lastAttempt in 0 until RETRY_INTERVAL_MS) return false
        prefs.edit().putLong(LAST_ATTEMPT_KEY, nowMillis).apply()

        val downloaded = linkedMapOf<String, String>()
        for (name in sources) {
            val body = runCatching { fetchText(BASE_URL + name) }.getOrNull() ?: return false
            if (body.toByteArray(StandardCharsets.UTF_8).size > MAX_FILE_BYTES) return false
            val words = parseWords(body)
            if (words.size !in MIN_WORDS_PER_FILE..MAX_WORDS_PER_FILE) return false
            downloaded[name] = words.joinToString(separator = "\n", postfix = "\n")
        }

        if (!directory.exists() && !directory.mkdirs()) return false
        val temporaryFiles = linkedMapOf<String, File>()
        try {
            for ((name, text) in downloaded) {
                val temporary = File(directory, "$name.tmp")
                temporary.outputStream().buffered().use { output ->
                    output.write(text.toByteArray(StandardCharsets.UTF_8))
                    output.flush()
                }
                temporaryFiles[name] = temporary
            }
            for ((name, temporary) in temporaryFiles) {
                val destination = File(directory, name)
                if (!temporary.renameTo(destination)) return false
            }
        } catch (_: Exception) {
            temporaryFiles.values.forEach { it.delete() }
            return false
        }
        prefs.edit().putLong(LAST_SUCCESS_KEY, nowMillis).apply()
        return true
    }

    /** Accept only one Arabic word per line; reject dialogue, metadata, digits, and other text. */
    internal fun parseWords(text: String): List<String> {
        val words = linkedSetOf<String>()
        text.lineSequence().forEach { raw ->
            val word = raw.trim()
            if (word.isNotEmpty() && word.codePointCount(0, word.length) <= MAX_WORD_CODE_POINTS && arabicWord.matches(word)) {
                words += word
            }
        }
        return words.toList()
    }

    internal fun needsRefresh(hasAllFiles: Boolean, lastSuccessMillis: Long, nowMillis: Long): Boolean =
        !hasAllFiles || nowMillis - lastSuccessMillis >= REFRESH_INTERVAL_MS

    private fun isValidCacheFile(file: File): Boolean {
        if (!file.isFile || file.length() !in 1..MAX_FILE_BYTES.toLong()) return false
        val count = runCatching { parseWords(file.readText(StandardCharsets.UTF_8)).size }.getOrDefault(0)
        return count in MIN_WORDS_PER_FILE..MAX_WORDS_PER_FILE
    }

    private fun downloadText(address: String): String? {
        val connection = (URL(address).openConnection() as? HttpURLConnection) ?: return null
        return try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 6_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "text/plain")
            connection.setRequestProperty("User-Agent", "YamanKeyboard-DialectWords")
            if (connection.responseCode !in 200..299) return null
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_FILE_BYTES) return null
                    output.write(buffer, 0, count)
                }
            }
            String(output.toByteArray(), StandardCharsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }
}
