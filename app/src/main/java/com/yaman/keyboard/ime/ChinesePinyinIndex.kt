package com.yaman.keyboard.ime

import java.text.Normalizer
import java.util.Locale

internal data class ChinesePinyinRecord(val word: String, val pinyin: String)
internal data class ChinesePinyinSyllable(val letters: String, val tone: Int)
internal data class ChinesePinyinNextChoice(val pinyinKey: String, val character: String)
internal data class ChinesePinyinSuggestionPage(val candidates: List<String>, val hasMore: Boolean)

private data class PinyinSyllable(val start: Int, val endExclusive: Int, val tone: Int)
private data class ParsedPinyin(
    val letters: String,
    val tonesAtLetters: Map<Int, Int>,
    val syllables: List<PinyinSyllable>,
) {
    val hasExplicitTone: Boolean get() = tonesAtLetters.isNotEmpty()
}

/** Pinyin matching is tone-insensitive until the user explicitly types a tone mark or number. */
internal class ChinesePinyinIndex private constructor(
    records: List<ChinesePinyinRecord>,
    mappedReader: ChinesePinyinBinaryReader?,
) {
    internal constructor(records: List<ChinesePinyinRecord>) : this(records, null)
    internal constructor(mappedReader: ChinesePinyinBinaryReader) : this(emptyList(), mappedReader)

    private data class Entry(
        val word: String,
        val reading: ParsedPinyin,
        val sourceOrder: Int,
        val identityKey: String,
        val isBlocked: Boolean,
        val toneSignature: String,
    )
    private data class FollowingKey(val character: String, val pinyin: String, val tone: Int)

    private val entries: List<Entry> = records.mapIndexedNotNull(::entryFor)
    private val mappedBackend: MappedBackend? = mappedReader?.let(::MappedBackend)
    private val followingEntriesByKey: Map<FollowingKey, List<Entry>> = if (mappedBackend == null) entries.mapNotNull { entry ->
        val firstCharacter = hanCharacterAt(entry.word, 0) ?: return@mapNotNull null
        val firstSyllable = entry.reading.syllables.firstOrNull() ?: return@mapNotNull null
        val letters = entry.reading.letters.substring(firstSyllable.start, firstSyllable.endExclusive)
        FollowingKey(firstCharacter, letters, firstSyllable.tone) to entry
    }.groupBy({ it.first }, { it.second }) else emptyMap()
    private val entriesByWord = if (mappedBackend == null) entries.groupBy(Entry::word) else emptyMap()
    private val byAnyLetter = if (mappedBackend == null) buildLetterIndex(entries) else arrayOfNulls<MutableList<Entry>>(26)
    private val byTwoLetters = if (mappedBackend == null) buildBigramIndex(entries) else arrayOfNulls<MutableList<Entry>>(26 * 26)

    private fun entryFor(index: Int, record: ChinesePinyinRecord): Entry? {
        if (!isLearnableSuggestionWord(record.word, Lang.ZH)) return null
        val reading = parseReading(record.pinyin) ?: return null
        if (reading.letters.isEmpty()) return null
        return Entry(
            record.word,
            reading,
            index,
            suggestionIdentityKey(record.word, Lang.ZH),
            SharedSuggestionPolicy.containsBlockedWord(record.word),
            toneSignature(reading, reading.letters.length),
        )
    }

    private fun entryFor(index: Int, record: ChinesePinyinBinaryReader.Record): Entry? =
        entryFor(index, ChinesePinyinRecord(record.word, record.pinyin))

    private fun allEntries(): Sequence<Entry> = mappedBackend?.allEntries() ?: entries.asSequence()

    private fun candidatePool(letters: String): Sequence<Entry>? {
        mappedBackend?.let { return it.candidates(letters) }
        val bucket = if (letters.length == 1) {
            byAnyLetter[letters[0] - 'a']
        } else {
            val first = letters[0] - 'a'
            val second = letters[1] - 'a'
            if (first in 0..25 && second in 0..25) byTwoLetters[first * 26 + second] else null
        }
        return bucket?.asSequence()
    }

    private fun entriesForWord(word: String): Sequence<Entry> = mappedBackend?.entriesForWord(word)
        ?: entriesByWord[word].orEmpty().asSequence()

    private fun entriesForFollowingKey(key: FollowingKey): Sequence<Entry> = mappedBackend?.entriesForFollowingKey(key)
        ?: followingEntriesByKey[key].orEmpty().asSequence()

    /** Lookup tables are decoded from metadata; records remain lazy in mmap. */
    private inner class MappedBackend(private val reader: ChinesePinyinBinaryReader) {
        fun allEntries(): Sequence<Entry> = (0 until reader.size).asSequence().mapNotNull(::entryAt)
        fun candidates(letters: String): Sequence<Entry>? {
            val ids = if (letters.length == 1) reader.letterIds(letters[0] - 'a') else {
                val a = letters[0] - 'a'; val b = letters[1] - 'a'
                if (a in 0..25 && b in 0..25) reader.bigramIds(a * 26 + b) else emptySequence()
            }
            return ids.mapNotNull(::entryAt)
        }
        fun entriesForWord(word: String): Sequence<Entry> {
            val character = hanCharacterAt(word, 0) ?: return emptySequence()
            return reader.firstCharacterIds(character).mapNotNull(::entryAt).filter { it.word == word }
        }
        fun entriesForFollowingKey(key: FollowingKey): Sequence<Entry> =
            reader.followingIds(ChinesePinyinBinaryReader.FollowingKey(key.character, key.pinyin, key.tone))
                .mapNotNull(::entryAt)
        private fun entryAt(recordId: Int): Entry? = entryFor(recordId, reader.recordAt(recordId))
    }

    fun topCandidates(maxSuggestions: Int): List<String> = allEntries()
        .filterNot { it.isBlocked }
        .distinctBy(Entry::identityKey)
        .take(maxSuggestions.coerceIn(0, 7))
        .map(Entry::word)
        .toList()

    private fun buildLetterIndex(source: List<Entry>): Array<MutableList<Entry>?> {
        val buckets = arrayOfNulls<MutableList<Entry>>(26)
        source.forEach { entry ->
            var seenLetters = 0L
            for (letter in entry.reading.letters) {
                val index = letter - 'a'
                if (index !in 0..25) continue
                val bit = 1L shl index
                if (seenLetters and bit != 0L) continue
                seenLetters = seenLetters or bit
                val bucket = buckets[index] ?: ArrayList<Entry>().also { buckets[index] = it }
                bucket.add(entry)
            }
        }
        return buckets
    }

    private fun buildBigramIndex(source: List<Entry>): Array<MutableList<Entry>?> {
        val buckets = arrayOfNulls<MutableList<Entry>>(26 * 26)
        val seenAtEntry = IntArray(26 * 26)
        source.forEachIndexed { entryIndex, entry ->
            val letters = entry.reading.letters
            val stamp = entryIndex + 1
            for (index in 0 until letters.lastIndex) {
                val first = letters[index] - 'a'
                val second = letters[index + 1] - 'a'
                if (first !in 0..25 || second !in 0..25) continue
                val key = first * 26 + second
                if (seenAtEntry[key] == stamp) continue
                seenAtEntry[key] = stamp
                val bucket = buckets[key] ?: ArrayList<Entry>().also { buckets[key] = it }
                bucket.add(entry)
            }
        }
        return buckets
    }

    fun suggest(
        input: String,
        maxSuggestions: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
        personalWords: List<String> = emptyList(),
    ): List<String> = suggestPage(
        input = input,
        pageSize = maxSuggestions.coerceIn(1, 7),
        firstPageSize = maxSuggestions.coerceIn(1, 7),
        learned = learned,
        suppressedCandidates = suppressedCandidates,
        personalWords = personalWords,
    ).candidates

    fun suggestPage(
        input: String,
        offset: Int = 0,
        pageSize: Int = 7,
        firstPageSize: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
        personalWords: List<String> = emptyList(),
    ): ChinesePinyinSuggestionPage {
        val query = parsePinyin(input) ?: return ChinesePinyinSuggestionPage(emptyList(), false)
        if (query.letters.isEmpty()) return ChinesePinyinSuggestionPage(emptyList(), false)
        val limit = pageSize.coerceIn(1, 7)
        val safeOffset = offset.coerceAtLeast(0)
        val firstPageLimit = firstPageSize.coerceIn(1, 7)
        val pool = candidatePool(query.letters) ?: return ChinesePinyinSuggestionPage(emptyList(), false)
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        if (safeOffset == 0 && limit <= firstPageLimit) {
            return suggestFirstPage(query, pool, limit, firstPageLimit, learned, suppressed, personalWords)
        }
        val matches = mutableListOf<Entry>()
        val seenMatches = hashSetOf<String>()
        for (entry in pool) {
            if (Thread.currentThread().isInterrupted) return ChinesePinyinSuggestionPage(emptyList(), false)
            if (!hasMatchingOccurrence(query, entry.reading)) continue
            if (entry.identityKey in suppressed || entry.isBlocked || !seenMatches.add(entry.identityKey)) continue
            matches += entry
        }
        matches.sortWith(
            compareByDescending<Entry> { learned[it.identityKey] ?: 0 }
                .thenBy { it.sourceOrder },
        )
        if (matches.isEmpty()) return ChinesePinyinSuggestionPage(emptyList(), false)

        val exact = matches.filter { it.reading.letters == query.letters }
        val longer = matches.filter { it.reading.letters.length > query.letters.length }
        val personal = personalWords.firstOrNull { word ->
            matches.any { suggestionIdentityKey(it.word, Lang.ZH) == suggestionIdentityKey(word, Lang.ZH) }
        }
        val preferredExact = exact.firstOrNull { query.letters == "ni" && it.word == "你" }
        val exactTail = exact.filterNot { it == preferredExact }
        val allExactTop = listOfNotNull(preferredExact) + if (query.hasExplicitTone) {
            exactTail
        } else {
            exactMatchesWithToneVariety(exactTail, exactTail.size)
        }
        val firstExactTop = listOfNotNull(preferredExact) + if (query.hasExplicitTone) {
            exactTail.take((firstPageLimit - (if (preferredExact == null) 0 else 1)).coerceAtLeast(0))
        } else {
            exactMatchesWithToneVariety(
                exactTail,
                (firstPageLimit - (if (preferredExact == null) 0 else 1)).coerceAtLeast(0),
            )
        }
        val remainingSlots = (firstPageLimit - firstExactTop.size).coerceAtLeast(0)
        val firstLongerTop = interleaveToneSignatures(longer, remainingSlots)
        val firstPageBase = (firstExactTop.map(Entry::word) + firstLongerTop.map(Entry::word)).take(firstPageLimit)
        val pagePersonal = personal?.takeUnless { it == preferredExact?.word }
        val firstPage = placeChinesePersonalization(
            firstPageBase,
            pagePersonal,
            preferredFirst = preferredExact?.word,
            limit = firstPageLimit,
        )
        val allLongerTop = interleaveToneSignatures(longer, longer.size)
        val seen = firstPage.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        val tail = (allExactTop.map(Entry::word) + allLongerTop.map(Entry::word)).filter { word ->
            isLearnableSuggestionWord(word, Lang.ZH) && !SharedSuggestionPolicy.containsBlockedWord(word) &&
                seen.add(suggestionIdentityKey(word, Lang.ZH))
        }
        val allCandidates = firstPage + tail
        val candidates = allCandidates.drop(safeOffset).take(limit)
        return ChinesePinyinSuggestionPage(
            candidates = candidates,
            hasMore = allCandidates.size > safeOffset + candidates.size,
        )
    }

    private fun suggestFirstPage(
        query: ParsedPinyin,
        pool: Sequence<Entry>,
        pageSize: Int,
        firstPageLimit: Int,
        learned: Map<String, Int>,
        suppressed: Set<String>,
        personalWords: List<String>,
    ): ChinesePinyinSuggestionPage {
        val rank = Comparator<Entry> { left, right ->
            val leftLearned = learned[left.identityKey] ?: 0
            val rightLearned = learned[right.identityKey] ?: 0
            if (leftLearned != rightLearned) rightLearned.compareTo(leftLearned)
            else left.sourceOrder.compareTo(right.sourceOrder)
        }
        val exactTop = mutableListOf<Entry>()
        val exactToneGroups = linkedMapOf<String, MutableList<Entry>>()
        val longerToneGroups = linkedMapOf<String, MutableList<Entry>>()
        val seen = hashSetOf<String>()
        val personalOrder = linkedMapOf<String, Pair<Int, String>>()
        personalWords.forEachIndexed { index, word ->
            personalOrder.putIfAbsent(suggestionIdentityKey(word, Lang.ZH), index to word)
        }
        var personalMatch: String? = null
        var personalMatchOrder = Int.MAX_VALUE
        var preferredExact: String? = null
        var exactIsSingleSyllable = true
        var matchCount = 0

        for (entry in pool) {
            if (Thread.currentThread().isInterrupted) return ChinesePinyinSuggestionPage(emptyList(), false)
            if (!hasMatchingOccurrence(query, entry.reading)) continue
            val key = entry.identityKey
            if (key in suppressed || entry.isBlocked || !seen.add(key)) continue
            matchCount++
            personalOrder[key]?.let { (order, word) ->
                if (order < personalMatchOrder) {
                    personalMatch = word
                    personalMatchOrder = order
                }
            }

            if (entry.reading.letters == query.letters) {
                exactIsSingleSyllable = exactIsSingleSyllable && entry.reading.syllables.size == 1
                addTop(exactTop, entry, firstPageLimit, rank)
                val signature = entry.toneSignature
                addTop(exactToneGroups.getOrPut(signature) { mutableListOf() }, entry, firstPageLimit, rank)
                if (preferredExact == null && query.letters == "ni" && entry.word == "你") {
                    preferredExact = entry.word
                }
            } else if (entry.reading.letters.length > query.letters.length) {
                val signature = entry.toneSignature
                addTop(longerToneGroups.getOrPut(signature) { mutableListOf() }, entry, firstPageLimit, rank)
            }
        }
        if (matchCount == 0) return ChinesePinyinSuggestionPage(emptyList(), false)

        val preferredKey = preferredExact?.let { suggestionIdentityKey(it, Lang.ZH) }
        val exactSlots = (firstPageLimit - if (preferredExact == null) 0 else 1).coerceAtLeast(0)
        val exactGroupsWithoutPreferred = exactToneGroups.mapValues { (_, entries) ->
            entries.filterNot { it.identityKey == preferredKey }
        }
        val exactTail = when {
            exactSlots == 0 -> emptyList()
            query.hasExplicitTone -> exactTop
                .filterNot { it.identityKey == preferredKey }
                .take(exactSlots)
            exactIsSingleSyllable -> {
                val toneFirst = (1..4).mapNotNull { tone -> exactGroupsWithoutPreferred[tone.toString()]?.firstOrNull() }
                val toneFirstKeys = toneFirst.mapTo(hashSetOf()) { it.identityKey }
                val remaining = exactTop.asSequence()
                    .filterNot { it.identityKey == preferredKey }
                    .filterNot { it.identityKey in toneFirstKeys }
                    .take((exactSlots - toneFirst.size).coerceAtLeast(0))
                    .toList()
                (toneFirst + remaining).take(exactSlots)
            }
            else -> interleaveTopToneGroups(exactGroupsWithoutPreferred, exactSlots, rank)
        }
        val exactCandidates = listOfNotNull(preferredExact) + exactTail.map(Entry::word)
        val longerLimit = (firstPageLimit - exactCandidates.size).coerceAtLeast(0)
        val longerCandidates = interleaveTopToneGroups(longerToneGroups, longerLimit, rank).map(Entry::word)
        val firstPageBase = (exactCandidates + longerCandidates).take(firstPageLimit)
        val pagePersonal = personalMatch?.takeUnless { it == preferredExact }
        val firstPage = placeChinesePersonalization(
            firstPageBase,
            pagePersonal,
            preferredFirst = preferredExact,
            limit = firstPageLimit,
        )
        val candidates = firstPage.take(pageSize)
        return ChinesePinyinSuggestionPage(candidates, matchCount > candidates.size)
    }

    private fun addTop(
        candidates: MutableList<Entry>,
        candidate: Entry,
        limit: Int,
        rank: Comparator<Entry>,
    ) {
        if (limit <= 0) return
        var insertionIndex = 0
        while (insertionIndex < candidates.size && rank.compare(candidates[insertionIndex], candidate) <= 0) {
            insertionIndex++
        }
        if (insertionIndex >= limit) return
        candidates.add(insertionIndex, candidate)
        if (candidates.size > limit) candidates.removeAt(candidates.lastIndex)
    }

    private fun interleaveTopToneGroups(
        groups: Map<String, List<Entry>>,
        limit: Int,
        rank: Comparator<Entry>,
    ): List<Entry> {
        if (limit <= 0) return emptyList()
        val orderedGroups = groups.values.filter { it.isNotEmpty() }.sortedWith { left, right ->
            rank.compare(left.first(), right.first())
        }
        val result = ArrayList<Entry>(limit)
        var index = 0
        while (result.size < limit) {
            var addedAtIndex = false
            orderedGroups.forEach { group ->
                group.getOrNull(index)?.let {
                    if (result.size < limit) result += it
                    addedAtIndex = true
                }
            }
            if (!addedAtIndex) break
            index++
        }
        return result
    }

    fun selectedSyllableFor(word: String, input: String): ChinesePinyinSyllable? {
        val query = parsePinyin(input) ?: return null
        if (query.letters.isEmpty()) return null
        val entry = entriesForWord(word)
            .filter { it.reading.letters.startsWith(query.letters) && it.reading.syllables.size == 1 }
            .filter { toneConstraintsMatch(query, it.reading) }
            .minByOrNull(Entry::sourceOrder) ?: return null
        return syllableAt(entry, 0)
    }

    fun isExactSingleSyllableMatch(word: String, input: String): Boolean {
        val query = parsePinyin(input) ?: return false
        if (query.letters.isEmpty()) return false
        return entriesForWord(word).any { entry ->
            entry.reading.syllables.size == 1 &&
                entry.reading.letters == query.letters && toneConstraintsMatch(query, entry.reading)
        }
    }

    /** The index reading for a chosen word when the typed Pinyin is a valid prefix of it. */
    fun readingForPrefix(word: String, input: String): List<ChinesePinyinSyllable>? {
        val query = parsePinyin(input) ?: return null
        if (query.letters.isEmpty()) return null
        val entry = entriesForWord(word)
            .filter { it.reading.letters.startsWith(query.letters) }
            .filter { toneConstraintsMatch(query, it.reading) }
            .minByOrNull(Entry::sourceOrder) ?: return null
        return entry.reading.syllables.indices.map { syllableAt(entry, it) }
    }

    fun matchesInput(word: String, input: String): Boolean {
        val query = parsePinyin(input) ?: return false
        return query.letters.isNotEmpty() && entriesForWord(word).any { entry ->
            entry.reading.letters.startsWith(query.letters) && toneConstraintsMatch(query, entry.reading)
        }
    }

    fun matchesSuggestionInput(word: String, input: String): Boolean {
        val query = parsePinyin(input) ?: return false
        if (query.letters.isEmpty()) return false
        return entriesForWord(word).any { hasMatchingOccurrence(query, it.reading) }
    }

    fun suggestFollowing(
        firstCharacter: String,
        firstSyllable: ChinesePinyinSyllable,
        maxSuggestions: Int = 7,
        learned: Map<String, Int> = emptyMap(),
        suppressedCandidates: Set<String> = emptySet(),
        personalWords: List<String> = emptyList(),
        preferredNext: ChinesePinyinNextChoice? = null,
    ): List<String> {
        if (!isSingleHanCharacter(firstCharacter)) return emptyList()
        val limit = maxSuggestions.coerceIn(1, 7)
        val suppressed = suppressedCandidates.mapTo(hashSetOf()) { suggestionIdentityKey(it, Lang.ZH) }
        val matching = entriesForFollowingKey(FollowingKey(firstCharacter, firstSyllable.letters, firstSyllable.tone))
            .filterNot { it.identityKey in suppressed || it.isBlocked }
            .distinctBy { it.identityKey }
            .sortedWith(compareByDescending<Entry> { learned[it.identityKey] ?: 0 }.thenBy { it.sourceOrder })
            .toList()
        val continuationEntries = matching.filter { entry ->
            entry.word.codePointCount(0, entry.word.length) >= 2 && entry.reading.syllables.size >= 2
        }
        if (continuationEntries.isEmpty() && preferredNext == null) return emptyList()
        val singleCharacterCandidates = continuationEntries.mapNotNull { entry ->
            val start = entry.word.offsetByCodePoints(0, 1)
            val end = entry.word.offsetByCodePoints(start, 1)
            entry.word.substring(start, end).takeIf(::isSingleHanCharacter)
        }.distinctBy { suggestionIdentityKey(it, Lang.ZH) }
        val personalCompound = personalWords.firstOrNull { word ->
            val key = suggestionIdentityKey(word, Lang.ZH)
            continuationEntries.any { it.identityKey == key }
        }
        val compounds = if (personalCompound == null) continuationEntries.map(Entry::word)
        else listOf(personalCompound) + continuationEntries.map(Entry::word).filterNot { it == personalCompound }
        val preferred = preferredNext?.takeIf { next ->
            isSingleHanCharacter(next.character) &&
                suggestionIdentityKey(next.character, Lang.ZH) !in suppressed &&
                !SharedSuggestionPolicy.containsBlockedWord(next.character) &&
                matchesInput(next.character, next.pinyinKey)
        }?.character
        return placeChinesePersonalization(singleCharacterCandidates + compounds, null, preferred, limit)
    }

    fun followingSyllable(
        firstCharacter: String,
        firstSyllable: ChinesePinyinSyllable,
        nextCharacter: String,
    ): ChinesePinyinSyllable? {
        if (!isSingleHanCharacter(firstCharacter) || !isSingleHanCharacter(nextCharacter)) return null
        return entriesForFollowingKey(FollowingKey(firstCharacter, firstSyllable.letters, firstSyllable.tone))
            .filterNot(Entry::isBlocked)
            .filter { it.reading.syllables.size >= 2 }
            .filter { entry -> suggestionIdentityKey(hanCharacterAt(entry.word, 1).orEmpty(), Lang.ZH) ==
                suggestionIdentityKey(nextCharacter, Lang.ZH) }
            .minByOrNull(Entry::sourceOrder)?.let { syllableAt(it, 1) }
    }

    private fun hanCharacterAt(word: String, index: Int): String? {
        val count = word.codePointCount(0, word.length)
        if (index !in 0 until count) return null
        val start = word.offsetByCodePoints(0, index)
        val end = word.offsetByCodePoints(start, 1)
        return word.substring(start, end).takeIf(::isSingleHanCharacter)
    }

    private fun syllableAt(entry: Entry, index: Int): ChinesePinyinSyllable {
        val syllable = entry.reading.syllables[index]
        return ChinesePinyinSyllable(
            letters = entry.reading.letters.substring(syllable.start, syllable.endExclusive),
            tone = syllable.tone,
        )
    }

    companion object {
        private val TONE_MARKS = mapOf(
            '\u0304' to 1, // macron
            '\u0301' to 2, // acute
            '\u030c' to 3, // caron
            '\u0300' to 4, // grave
        )

        private fun exactMatchesWithToneVariety(exact: List<Entry>, limit: Int): List<Entry> {
            if (exact.isEmpty() || limit <= 0) return emptyList()
            val oneSyllable = exact.all { it.reading.syllables.size == 1 }
            if (!oneSyllable) return interleaveToneSignatures(exact, limit)

            val byTone = exact.groupBy { it.reading.syllables.first().tone }
            val result = ArrayList<Entry>(limit)
            // When an unmarked one-syllable Pinyin spelling has the four standard tones,
            // show one attested option for each tone before filling any remaining exact slots.
            for (tone in 1..4) byTone[tone]?.firstOrNull()?.let(result::add)
            val used = result.mapTo(hashSetOf()) { it.identityKey }
            exact.asSequence().filterNot { it.identityKey in used }
                .take((limit - result.size).coerceAtLeast(0)).forEach(result::add)
            return result
        }

        private fun interleaveToneSignatures(entries: List<Entry>, limit: Int): List<Entry> {
            if (limit <= 0) return emptyList()
            val groups = linkedMapOf<String, ArrayDeque<Entry>>()
            entries.forEach { entry ->
                val signature = entry.toneSignature
                groups.getOrPut(signature) { ArrayDeque() }.addLast(entry)
            }
            val result = ArrayList<Entry>(minOf(limit, entries.size))
            while (result.size < limit && groups.isNotEmpty()) {
                val iterator = groups.values.iterator()
                while (iterator.hasNext() && result.size < limit) {
                    val group = iterator.next()
                    if (group.isNotEmpty()) result += group.removeFirst()
                    if (group.isEmpty()) iterator.remove()
                }
            }
            return result
        }

        private fun hasMatchingOccurrence(query: ParsedPinyin, reading: ParsedPinyin): Boolean {
            if (!query.hasExplicitTone && query.letters.length in 1..2) {
                return reading.letters.contains(query.letters)
            }
            var offset = reading.letters.indexOf(query.letters)
            while (offset >= 0) {
                if (toneConstraintsMatch(query, reading, offset)) return true
                offset = reading.letters.indexOf(query.letters, offset + 1)
            }
            return false
        }

        private fun toneConstraintsMatch(query: ParsedPinyin, reading: ParsedPinyin, matchOffset: Int = 0): Boolean {
            if (!query.hasExplicitTone) return true
            return query.tonesAtLetters.all { (letterIndex, tone) ->
                val readingIndex = matchOffset + letterIndex
                reading.syllables.firstOrNull { readingIndex in it.start until it.endExclusive }?.tone == tone
            }
        }

        private fun toneSignature(reading: ParsedPinyin, prefixLength: Int): String = reading.syllables
            .filter { it.start < prefixLength }
            .joinToString(separator = ".") { it.tone.toString() }

        internal fun canonicalInputKey(input: String): String? = parsePinyin(input)?.let { query ->
            if (query.letters.isEmpty()) return@let null
            buildString {
                query.letters.forEachIndexed { index, letter ->
                    append(letter)
                    query.tonesAtLetters[index]?.let(::append)
                }
            }
        }

        internal fun canonicalLettersKey(input: String): String? =
            parsePinyin(input)?.letters?.takeIf(String::isNotEmpty)

        private fun parseReading(raw: String): ParsedPinyin? {
            val tokens = raw.trim().split(Regex("[\\s'’\\-]+")).filter(String::isNotEmpty)
            if (tokens.isEmpty()) return null
            val letters = StringBuilder()
            val syllables = ArrayList<PinyinSyllable>(tokens.size)
            val tones = linkedMapOf<Int, Int>()
            for (token in tokens) {
                val syllable = parsePinyin(token) ?: return null
                if (syllable.letters.isEmpty()) return null
                val start = letters.length
                letters.append(syllable.letters)
                val end = letters.length
                val tone = syllable.tonesAtLetters.values.lastOrNull() ?: 0
                syllables += PinyinSyllable(start, end, tone)
                syllable.tonesAtLetters.forEach { (index, value) -> tones[start + index] = value }
            }
            return ParsedPinyin(letters.toString(), tones, syllables)
        }

        private fun parsePinyin(raw: String): ParsedPinyin? {
            val normalized = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val letters = StringBuilder()
            val tones = linkedMapOf<Int, Int>()
            var lastLetterIndex = -1
            for (char in normalized) {
                when {
                    char.isWhitespace() || char == '\'' || char == '’' || char == '-' -> Unit
                    char in '1'..'5' -> {
                        if (lastLetterIndex < 0) return null
                        tones[lastLetterIndex] = char.digitToInt()
                    }
                    char == ':' -> {
                        if (lastLetterIndex >= 0 && letters[lastLetterIndex] == 'u') {
                            letters.setCharAt(lastLetterIndex, 'v')
                        }
                    }
                    Character.getType(char.code) == Character.NON_SPACING_MARK.toInt() -> {
                        if (lastLetterIndex < 0) return null
                        when {
                            char == '\u0308' && letters[lastLetterIndex] == 'u' -> letters.setCharAt(lastLetterIndex, 'v')
                            char in TONE_MARKS -> tones[lastLetterIndex] = TONE_MARKS.getValue(char)
                        }
                    }
                    char in 'a'..'z' -> {
                        letters.append(char)
                        lastLetterIndex = letters.lastIndex
                    }
                    else -> return null
                }
            }
            if (letters.any { it !in 'a'..'z' && it != 'v' }) return null
            return ParsedPinyin(letters.toString(), tones, emptyList())
        }
    }
}

internal fun isSingleHanCharacter(text: String): Boolean = text.codePointCount(0, text.length) == 1 &&
    text.isNotEmpty() && Character.UnicodeScript.of(text.codePointAt(0)) == Character.UnicodeScript.HAN

private fun placeChinesePersonalization(
    base: List<String>,
    personal: String?,
    preferredFirst: String?,
    limit: Int,
): List<String> {
    if (limit <= 0) return emptyList()
    val result = mutableListOf<String>()
    val seen = hashSetOf<String>()
    fun add(candidate: String) {
        if (!isLearnableSuggestionWord(candidate, Lang.ZH) || SharedSuggestionPolicy.containsBlockedWord(candidate)) return
        if (seen.add(suggestionIdentityKey(candidate, Lang.ZH))) result += candidate
    }
    preferredFirst?.let(::add)
    base.forEach(::add)
    if (personal != null && isLearnableSuggestionWord(personal, Lang.ZH) && !SharedSuggestionPolicy.containsBlockedWord(personal)) {
        val key = suggestionIdentityKey(personal, Lang.ZH)
        val existing = result.indexOfFirst { suggestionIdentityKey(it, Lang.ZH) == key }
        if (existing >= 0) {
            result.removeAt(existing)
            seen.remove(key)
        }
        while (result.size >= limit.coerceAtLeast(1)) {
            val removed = result.removeAt(result.lastIndex)
            seen.remove(suggestionIdentityKey(removed, Lang.ZH))
        }
        while (result.size >= limit.coerceAtLeast(1)) {
            val removed = result.removeAt(result.lastIndex)
            seen.remove(suggestionIdentityKey(removed, Lang.ZH))
        }
        result.add(0, personal)
        seen.add(key)
    }
    return result.take(limit)
}

private val CHINESE_PINYIN_SEQUENCE = Regex(
    "[A-Za-züÜvVāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ\\u0304\\u0301\\u030c\\u0300\\u0308:1-5'’]+(?:\\s+[A-Za-züÜvVāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ\\u0304\\u0301\\u030c\\u0300\\u0308:1-5'’]+)*\\s*$",
)

/** Exact trailing Pinyin composition range, including a typed syllable separator. */
internal fun chinesePinyinComposition(beforeCursor: String): String =
    CHINESE_PINYIN_SEQUENCE.find(beforeCursor)?.value.orEmpty()

/** Normalize a trailing Chinese Pinyin query, retaining spaces between typed syllables. */
internal fun chinesePinyinPrefix(beforeCursor: String): String = chinesePinyinComposition(beforeCursor).trim()

internal fun pinyinToneVariants(base: String): List<String> = when (base.lowercase(Locale.ROOT)) {
    "a" -> listOf("ā", "á", "ǎ", "à")
    "e" -> listOf("ē", "é", "ě", "è")
    "i" -> listOf("ī", "í", "ǐ", "ì")
    "o" -> listOf("ō", "ó", "ǒ", "ò")
    "u" -> listOf("ū", "ú", "ǔ", "ù")
    "v", "ü" -> listOf("ǖ", "ǘ", "ǚ", "ǜ")
    else -> emptyList()
}

internal val PINYIN_TONE_MARKS = listOf("ˉ", "ˊ", "ˇ", "ˋ")

internal fun pinyinTonePickerOptions(currentVariants: List<String>): List<String> =
    currentVariants.takeIf { it.size == 4 } ?: PINYIN_TONE_MARKS

internal fun pinyinBaseForToneVariant(variant: String): String? = when (variant.lowercase(Locale.ROOT)) {
    "ā", "á", "ǎ", "à" -> "a"
    "ē", "é", "ě", "è" -> "e"
    "ī", "í", "ǐ", "ì" -> "i"
    "ō", "ó", "ǒ", "ò" -> "o"
    "ū", "ú", "ǔ", "ù" -> "u"
    "ǖ", "ǘ", "ǚ", "ǜ" -> "v"
    else -> null
}

internal data class PinyinToneReplacement(val text: String, val cursorPosition: Int, val replacedIndex: Int)

private fun pinyinVowelBase(character: Char): String? =
    pinyinBaseForToneVariant(character.toString()) ?: when (character.lowercaseChar()) {
        'a', 'e', 'i', 'o', 'u' -> character.lowercaseChar().toString()
        'v', 'ü' -> "v"
        else -> null
    }

private fun isPinyinCombiningMark(character: Char): Boolean =
    Character.getType(character.code) == Character.NON_SPACING_MARK.toInt()

private fun pinyinVowelBaseAt(text: String, index: Int): String? {
    if (index !in text.indices) return null
    var baseIndex = index
    while (baseIndex >= 0 && isPinyinCombiningMark(text[baseIndex])) baseIndex--
    if (baseIndex < 0) return null
    val character = text[baseIndex]
    val base = pinyinVowelBase(character) ?: return null
    var nextIndex = baseIndex + 1
    var hasDiaeresis = false
    while (nextIndex < text.length && isPinyinCombiningMark(text[nextIndex])) {
        if (text[nextIndex] == '\u0308') hasDiaeresis = true
        nextIndex++
    }
    return if (character.lowercaseChar() == 'u' && hasDiaeresis) "v" else base
}

private fun previousPinyinVowelIndex(text: String, beforeExclusive: Int): Int? {
    var index = beforeExclusive - 1
    while (index >= 0 && isPinyinCombiningMark(text[index])) index--
    return index.takeIf { it >= 0 && pinyinVowelBaseAt(text, it) != null }
}

private fun isPinyinRunCharacter(character: Char): Boolean =
    character in 'a'..'z' || character in 'A'..'Z' ||
        pinyinVowelBase(character) != null || isPinyinCombiningMark(character)

/** Find the tone-bearing vowel of the final syllable using standard Hanyu Pinyin placement. */
private fun pinyinToneTargetIndex(beforeCursor: String): Int? {
    if (beforeCursor.isEmpty()) return null
    var runStart = beforeCursor.lastIndex
    while (runStart > 0 && isPinyinRunCharacter(beforeCursor[runStart - 1])) runStart--
    var nucleusEnd = beforeCursor.length
    while (nucleusEnd > runStart && isPinyinCombiningMark(beforeCursor[nucleusEnd - 1])) nucleusEnd--
    val ending = beforeCursor.substring(runStart, nucleusEnd).lowercase(Locale.ROOT)
    when {
        ending.endsWith("ng") -> nucleusEnd -= 2
        ending.endsWith("n") || ending.endsWith("r") -> nucleusEnd--
    }
    var cursor = nucleusEnd
    val reverseVowelIndices = ArrayList<Int>(3)
    while (cursor > runStart) {
        val vowelIndex = previousPinyinVowelIndex(beforeCursor, cursor) ?: break
        if (vowelIndex < runStart) break
        reverseVowelIndices += vowelIndex
        cursor = vowelIndex
    }
    val vowelIndices = reverseVowelIndices.asReversed()
    if (vowelIndices.isEmpty()) return null
    return vowelIndices.firstOrNull { pinyinVowelBaseAt(beforeCursor, it) == "a" }
        ?: vowelIndices.firstOrNull { pinyinVowelBaseAt(beforeCursor, it) == "e" }
        ?: vowelIndices.zipWithNext().firstOrNull { (left, right) ->
            pinyinVowelBaseAt(beforeCursor, left) == "o" && pinyinVowelBaseAt(beforeCursor, right) == "u"
        }?.first
        ?: vowelIndices.lastOrNull()
}

/** Return the four marks for the syllable's correct Hanyu Pinyin tone-bearing vowel. */
internal fun pinyinToneVariantsForInput(typedVowel: String, beforeCursor: String): List<String> {
    val typedBase = typedVowel.singleOrNull()?.let(::pinyinVowelBase) ?: return emptyList()
    val lastBase = pinyinVowelBaseAt(beforeCursor, beforeCursor.lastIndex) ?: return emptyList()
    if (typedBase != lastBase) return emptyList()
    val toneBase = pinyinToneTargetIndex(beforeCursor)?.let { pinyinVowelBaseAt(beforeCursor, it) } ?: typedBase
    return pinyinToneVariants(toneBase)
}

internal fun pinyinToneVariantsAtCursor(beforeCursor: String): List<String> {
    val target = pinyinToneTargetIndex(beforeCursor) ?: return emptyList()
    val toneBase = pinyinVowelBaseAt(beforeCursor, target) ?: return emptyList()
    return pinyinToneVariants(toneBase)
}

/** Replace the syllable's tone-bearing vowel at a collapsed cursor; do not insert another letter. */
internal fun replacePinyinToneAtCursor(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    toneVariant: String,
): PinyinToneReplacement? {
    if (selectionStart != selectionEnd || selectionStart !in 1..text.length) return null
    val base = pinyinBaseForToneVariant(toneVariant) ?: return null
    val beforeCursor = text.substring(0, selectionStart)
    val replacedIndex = pinyinToneTargetIndex(beforeCursor) ?: return null
    if (pinyinVowelBaseAt(beforeCursor, replacedIndex) != base) return null
    var replacedEndIndex = replacedIndex + 1
    while (replacedEndIndex < selectionStart && isPinyinCombiningMark(text[replacedEndIndex])) replacedEndIndex++
    val replacement = if (text[replacedIndex].isUpperCase()) toneVariant.uppercase(Locale.ROOT) else toneVariant.lowercase(Locale.ROOT)
    val result = text.substring(0, replacedIndex) + replacement + text.substring(replacedEndIndex)
    val cursorPosition = selectionStart - (replacedEndIndex - replacedIndex - 1)
    return PinyinToneReplacement(result, cursorPosition, replacedIndex)
}
