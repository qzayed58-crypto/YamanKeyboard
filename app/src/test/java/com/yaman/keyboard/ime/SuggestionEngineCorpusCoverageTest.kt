package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Loads the real local corpus assets and exercises the same SuggestionEngine used by the IME. */
class SuggestionEngineCorpusCoverageTest {
    @Test fun realCorpusProvidesHundredsOfTwoLetterCompletionsAndContextTransitions() {
        val assets = findAssetsDirectory()
        val words = File(assets, "suggestion_words_ar_corpus.txt").readLines().filter(String::isNotBlank)
        val contexts = JsonStringArrayObjectParser(File(assets, "next_words_ar_corpus.json").readText()).parse()
        val directTransitions = linkedMapOf<String, MutableList<String>>()
        contexts.entries.sortedBy { entry ->
            val trimmed = entry.key.trim()
            if (trimmed == "^") 0 else trimmed.split(Regex("\\s+")).size
        }.forEach { (context, candidates) ->
            val previousWord = context.split(Regex("\\s+")).last()
            directTransitions.getOrPut(contextKey(listOf(previousWord), Lang.AR)) { mutableListOf() }.addAll(candidates)
        }
        val directTransitionsByWord = directTransitions.mapValues { (previousWord, candidates) ->
            candidates.distinctBy(::normalizeArabic)
                .filter { isLearnableSuggestionWord(it, Lang.AR) }
                .filterNot { normalizeArabic(it) == previousWord || SharedSuggestionPolicy.containsBlockedWord(it) }
        }
        assertEquals("The merged corpus should retain all 12,536 local Arabic suggestions", 12536, words.size)
        assertEquals("The merged corpus should contain only unique words", words.size, words.toSet().size)
        assertEquals("The complete corpus context asset should contain every generated context", 75359, contexts.size)

        val engine = SuggestionEngine.defaultForTests(
            corpusNextWords = contexts,
            arabicCorpusWords = words,
        )
        val wordsByTwoLetterPrefix = words.groupBy { normalizeArabic(firstLetters(it, 2)) }
        val wordCases = wordsByTwoLetterPrefix
            // و-initial prefixes go through the و-function, ب-initial prefixes
            // through the source-backed noun function, and ال prefixes through
            // the ال-function; those have dedicated tests rather than plain
            // corpus two-letter completion here.
            .filterKeys {
                it.codePointCount(0, it.length) == 2 &&
                    !it.startsWith("و") && !it.startsWith("ب") && it != "ال"
            }
            .filterValues { it.size <= 4 }
            .flatMap { (prefix, candidates) ->
                candidates.distinctBy(::normalizeArabic)
                    .filterNot { normalizeArabic(it) == prefix }
                    .map { prefix to it }
            }
        assertTrue("Expected at least 320 distinct two-letter completions after excluding function prefixes and already-complete words; got ${wordCases.size}", wordCases.size >= 320)

        var testedWordCases = 0
        wordCases.take(500).forEach { (prefix, expectedWord) ->
            val result = engine.suggest(prefix, "", enabled = false, language = Lang.AR, maxSuggestions = 7)
            assertTrue("Missing corpus completion '$expectedWord' for two-letter prefix '$prefix': $result", expectedWord in result)
            assertTrue("Corpus word completions must remain word-by-word: $result", result.none { ' ' in it })
            testedWordCases++
        }

        val oneLetterPrefixes = words.asSequence()
            .map { normalizeArabic(firstLetters(it, 1)) }
            .filter(String::isNotBlank)
            .distinct()
            .take(30)
            .toList()
        oneLetterPrefixes.forEach { prefix ->
            val result = engine.suggest(prefix, "", enabled = false, language = Lang.AR, maxSuggestions = 7)
            assertTrue("No corpus suggestion for available one-letter prefix '$prefix'", result.any { normalizeArabic(it).startsWith(prefix) })
        }

        val contextCases = contexts.entries
            .filter { it.key.split(Regex("\\s+")).size >= 2 && it.value.isNotEmpty() }
            .take(600)
        assertEquals("Expected 600 actual multi-word contexts from the full file", 600, contextCases.size)
        var testedTransitions = 0
        contextCases.forEach { (context, _) ->
            val previousWord = context.split(Regex("\\s+")).last()
            val directContext = contextKey(listOf(previousWord), Lang.AR)
            val expected = directTransitionsByWord[directContext].orEmpty().take(4).map(::normalizeArabic).toSet()
            val result = engine.suggest("", "$context ", enabled = false, language = Lang.AR, maxSuggestions = 7)
            val resultIdentities = result.map(::normalizeArabic).toSet()
            assertTrue("Last word '$previousWord' missed normalized direct next word(s) $expected; got $result", resultIdentities.containsAll(expected))
            assertTrue("Context suggestions must not contain complete sentences: $result", result.none { ' ' in it })
            testedTransitions += expected.size
        }

        val localChoices = listOf("شخصية", "محلية", "مفضلة")
        val multiOption = contexts.entries.first {
            val previousWord = it.key.split(Regex("\\s+")).last()
            val directKey = contextKey(listOf(previousWord), Lang.AR)
            it.key.split(Regex("\\s+")).size == 2 && it.value.size in 2..4 &&
                it.value.none(localChoices::contains) && directTransitionsByWord[directKey].orEmpty().size >= 4
        }
        val previousWord = multiOption.key.split(Regex("\\s+")).last()
        val directChoices = directTransitionsByWord[contextKey(listOf(previousWord), Lang.AR)].orEmpty().take(4)
        val mixed = engine.suggest(
            "", "${multiOption.key} ", enabled = true, language = Lang.AR, maxSuggestions = 7,
            learnedRecentNextWords = mapOf(previousWord to localChoices),
        )
        assertEquals("Local learned suggestions should lead the mixed seven-item row", localChoices.take(3), mixed.take(3))
        assertTrue("The next words after the immediately preceding word should remain visible", mixed.containsAll(directChoices))
        assertTrue("No more than four corpus completions should appear after three personal choices", mixed.count { it in directChoices } <= 4)

        println("REAL_CORPUS_ENGINE_CHECKS words=$testedWordCases one_letter_prefixes=${oneLetterPrefixes.size} contexts=${contextCases.size} transitions=$testedTransitions multi_option_context='${multiOption.key}'")
    }

    private fun findAssetsDirectory(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
            File("../app/src/main/assets"),
        )
        return candidates.firstOrNull { File(it, "suggestion_words_ar_corpus.txt").isFile }?.canonicalFile
            ?: error("Could not locate the local Arabic corpus assets from ${File(".").canonicalPath}")
    }

    private fun firstLetters(value: String, count: Int): String = value.filter(Char::isLetter).take(count)

    private fun normalizeArabic(value: String): String = buildString {
        value.lowercase(Locale.ROOT).forEach { char ->
            when {
                char == 'ـ' -> Unit
                Character.getType(char.code) in setOf(
                    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt(),
                ) -> Unit
                char in "أإآٱ" -> append('ا')
                char == 'ى' -> append('ي')
                else -> append(char)
            }
        }
    }
}

/** Minimal strict JSON reader for the generated object-of-string-arrays corpus asset. */
private class JsonStringArrayObjectParser(private val source: String) {
    private var position = 0

    fun parse(): Map<String, List<String>> {
        val result = linkedMapOf<String, List<String>>()
        skipWhitespace()
        expect('{')
        skipWhitespace()
        if (takeIf('}')) return result
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            expect(':')
            skipWhitespace()
            expect('[')
            val values = mutableListOf<String>()
            skipWhitespace()
            if (!takeIf(']')) {
                while (true) {
                    skipWhitespace()
                    values += readString()
                    skipWhitespace()
                    if (takeIf(']')) break
                    expect(',')
                }
            }
            result[key] = values
            skipWhitespace()
            if (takeIf('}')) break
            expect(',')
        }
        skipWhitespace()
        require(position == source.length) { "Unexpected trailing JSON at offset $position" }
        return result
    }

    private fun readString(): String {
        expect('"')
        val output = StringBuilder()
        while (position < source.length) {
            val char = source[position++]
            when (char) {
                '"' -> return output.toString()
                '\\' -> {
                    require(position < source.length) { "Incomplete JSON escape" }
                    when (val escaped = source[position++]) {
                        '"', '\\', '/' -> output.append(escaped)
                        'b' -> output.append('\b')
                        'f' -> output.append('\u000c')
                        'n' -> output.append('\n')
                        'r' -> output.append('\r')
                        't' -> output.append('\t')
                        'u' -> {
                            require(position + 4 <= source.length) { "Incomplete JSON unicode escape" }
                            output.append(source.substring(position, position + 4).toInt(16).toChar())
                            position += 4
                        }
                        else -> error("Invalid JSON escape: $escaped")
                    }
                }
                else -> output.append(char)
            }
        }
        error("Unterminated JSON string")
    }

    private fun skipWhitespace() {
        while (position < source.length && source[position].isWhitespace()) position++
    }

    private fun expect(char: Char) {
        require(position < source.length && source[position] == char) { "Expected '$char' at offset $position" }
        position++
    }

    private fun takeIf(char: Char): Boolean {
        if (position < source.length && source[position] == char) {
            position++
            return true
        }
        return false
    }
}
