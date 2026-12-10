package com.yaman.keyboard.ime

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinesePinyinIndexTest {
    private val records = listOf(
        ChinesePinyinRecord("妈", "ma1"),
        ChinesePinyinRecord("麻", "ma2"),
        ChinesePinyinRecord("马", "ma3"),
        ChinesePinyinRecord("骂", "ma4"),
        ChinesePinyinRecord("吗", "ma5"),
        ChinesePinyinRecord("码", "ma3"),
        ChinesePinyinRecord("猫", "mao1"),
        ChinesePinyinRecord("女", "nü3"),
        ChinesePinyinRecord("你", "ni3"),
        ChinesePinyinRecord("泥", "ni2"),
        ChinesePinyinRecord("行", "xing2"),
        ChinesePinyinRecord("行", "hang2"),
        ChinesePinyinRecord("十", "shi2"),
        ChinesePinyinRecord("上", "shang4"),
        ChinesePinyinRecord("书", "shu1"),
        ChinesePinyinRecord("双", "shuang1"),
        ChinesePinyinRecord("出", "chu1"),
        ChinesePinyinRecord("春", "chun1"),
        ChinesePinyinRecord("你好", "ni3 hao3"),
        ChinesePinyinRecord("MixA", "ma1"),
    )
    private val index = ChinesePinyinIndex(records)

    @Test fun emptyInputHasNoDefaultChineseCandidatesAndInitialLetterReturnsSevenHanzi() {
        assertEquals(emptyList<String>(), index.topCandidates(7))
        assertEquals(emptyList<String>(), index.suggest(""))
        assertEquals(emptyList<String>(), index.suggestPage("", pageSize = 7).candidates)
        assertEquals(listOf("妈", "麻", "马", "骂", "吗", "码", "猫"), index.suggest("m", maxSuggestions = 9))
    }

    @Test fun pinyinPrefixMatchesLongerSyllablesAndWords() {
        assertEquals(listOf("妈", "麻", "马", "骂", "吗", "码", "猫"), index.suggest("ma"))
        assertTrue(index.suggest("ma").contains("猫"))
        assertEquals(listOf("十"), index.suggest("shi"))
        assertFalse(index.suggest("shi").contains("上"))
        assertEquals(listOf("书", "双"), index.suggest("shu"))
        assertTrue(index.suggest("shu").contains("双"))
        assertEquals(listOf("出", "春"), index.suggest("chu"))
        assertTrue(index.suggest("chu").contains("春"))
        assertEquals(emptyList<String>(), index.suggest("mab"))
        assertEquals(emptyList<String>(), index.suggest("shia"))
        assertTrue(index.suggest("nihao").contains("你好"))
        assertTrue(index.suggest("ni").contains("你好"))
        assertTrue(index.suggest("niha").contains("你好"))
    }

    @Test fun explicitToneNumberOrMarkFiltersToTheExactTone() {
        assertEquals(listOf("妈", "猫"), index.suggest("ma1"))
        assertEquals(listOf("麻"), index.suggest("ma2"))
        assertEquals(listOf("马", "码"), index.suggest("ma3"))
        assertEquals(listOf("骂"), index.suggest("ma4"))
        assertEquals(listOf("吗"), index.suggest("ma5"))
        assertEquals(listOf("马", "码"), index.suggest("mǎ"))
        assertEquals(listOf("泥"), index.suggest("ní"))
        assertEquals(listOf("你", "你好"), index.suggest("nǐ"))
        assertEquals(listOf("骂"), index.suggest("mà"))
    }

    @Test fun malformedPinyinTonePlacementAndMultiSyllableInputAreRejected() {
        assertEquals(emptyList<String>(), index.suggest("m\u0301a"))
        assertEquals(emptyList<String>(), index.suggest("ma1x"))
        assertEquals(emptyList<String>(), index.suggest("ma33"))
        assertEquals(emptyList<String>(), index.suggest("ma1 ni3"))
        assertEquals(listOf("骂"), index.suggest("ma4"))
        assertEquals(emptyList<String>(), index.suggest("ma6"))
    }

    @Test fun pinyinSearchSupportsTenLettersAndToneFilteringAcrossSyllables() {
        val word = "甲乙丙丁戊"
        val longIndex = ChinesePinyinIndex(
            listOf(ChinesePinyinRecord(word, "li1 li1 li1 li1 li1")),
        )

        assertEquals(listOf(word), longIndex.suggest("lilililili"))
        assertEquals(listOf(word), longIndex.suggest("li li li li li"))
        assertEquals(listOf(word), longIndex.suggest("li1 li1"))
        assertTrue(longIndex.suggest("lililililia").isEmpty())
    }

    @Test fun distinctReadingsForOneHanziAreSearchableWithoutDuplicatingTheCharacter() {
        assertEquals(listOf("行"), index.suggest("xing"))
        assertEquals(listOf("行"), index.suggest("hang2"))
        assertEquals(1, index.suggest("xing").count { it == "行" })
        assertEquals(emptyList<String>(), index.suggest("xing3"))
    }

    @Test fun candidateRowsKeepValidMultiCharacterWordsAndPersonalLearningPromotesMatches() {
        assertFalse(index.suggest("ma").contains("你好"))
        assertFalse(index.suggest("ma").contains("MixA"))
        assertTrue(index.suggest("ni").contains("你好"))
        assertTrue(index.suggest("nihao").contains("你好"))
        val ordinary = index.suggest("ma")
        val personalized = index.suggest("ma", personalWords = listOf("码"))
        assertEquals("码", personalized.first())
        assertEquals(ordinary.size, personalized.size)
        assertEquals(ordinary.filterNot { it == "码" }, personalized.drop(1))
    }

    @Test fun pinyinPagingIsUniqueAndCappedAtSevenResultsPerPage() {
        val paging = ChinesePinyinIndex(
            listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸", "子", "丑", "甲乙", "MixA")
                .map { ChinesePinyinRecord(it, "ni3") },
        )
        val first = paging.suggestPage("ni", offset = 0, pageSize = 9)
        val second = paging.suggestPage("ni", offset = 7, pageSize = 9)
        val beyondEnd = paging.suggestPage("ni", offset = 12, pageSize = 7)

        assertEquals(7, first.candidates.size)
        assertTrue(first.hasMore)
        assertEquals(5, second.candidates.size)
        assertFalse(second.hasMore)
        assertTrue(first.candidates.intersect(second.candidates).isEmpty())
        assertFalse((first.candidates + second.candidates).contains("甲乙"))
        assertFalse((first.candidates + second.candidates).contains("MixA"))
        assertEquals(emptyList<String>(), beyondEnd.candidates)
        assertFalse(beyondEnd.hasMore)
    }

    @Test fun supplementaryUnicode18HanziRemainsAValidSingleCharacterCandidate() {
        val modernHanzi = String(Character.toChars(0x323AF))
        val modernIndex = ChinesePinyinIndex(listOf(ChinesePinyinRecord(modernHanzi, "ma1")))

        assertTrue(isSingleHanCharacter(modernHanzi))
        assertTrue(isSuggestionLanguageText(modernHanzi, Lang.ZH))
        assertEquals(listOf(modernHanzi), modernIndex.suggest("ma1"))
        assertFalse(isSingleHanCharacter(modernHanzi + "你"))
    }

    @Test fun selectedCharacterCanResolveItsAttestedReadingFromAnInitialLetter() {
        assertEquals(ChinesePinyinSyllable("ma", 3), index.selectedSyllableFor("马", "m"))
        assertEquals(ChinesePinyinSyllable("ma", 3), index.selectedSyllableFor("马", "ma"))
    }

    @Test fun exactMatchingAndSuppressionRespectWholeSingleSyllableAndTone() {
        assertTrue(index.isExactSingleSyllableMatch("你", "ni"))
        assertTrue(index.isExactSingleSyllableMatch("你", "nǐ"))
        assertFalse(index.isExactSingleSyllableMatch("你", "ní"))
        assertFalse(index.isExactSingleSyllableMatch("你好", "ni"))
        assertTrue(index.matchesSuggestionInput("你", "ni"))
        assertTrue(index.matchesSuggestionInput("你好", "ni"))
        assertTrue(index.matchesSuggestionInput("你好", "niha"))
        assertEquals(listOf("麻", "马", "骂", "吗", "码", "猫"), index.suggest("ma", suppressedCandidates = setOf("妈")))
    }

    @Test fun umlautVColonAndToneVariantHelpersUseStandardPinyinForms() {
        assertEquals(listOf("女"), index.suggest("nǚ"))
        assertEquals(listOf("女"), index.suggest("nv3"))
        assertEquals(listOf("女"), index.suggest("nu:3"))
        assertEquals(listOf("ǖ", "ǘ", "ǚ", "ǜ"), pinyinToneVariants("v"))
        assertEquals(listOf("ā", "á", "ǎ", "à"), pinyinToneVariants("a"))
        assertEquals(4, pinyinToneVariants("e").size)
    }

    @Test fun pinyinCompositionAndToneReplacementFollowStandardPlacement() {
        assertEquals("ni3", chinesePinyinPrefix("你好 ni3"))
        assertEquals("", chinesePinyinPrefix("你好 "))
        assertEquals(listOf("ā", "á", "ǎ", "à"), pinyinToneVariantsForInput("o", "xiao"))
        assertEquals(listOf("ē", "é", "ě", "è"), pinyinToneVariantsForInput("e", "xie"))
        assertEquals(listOf("ī", "í", "ǐ", "ì"), pinyinToneVariantsForInput("i", "gui"))
        assertEquals(listOf("ū", "ú", "ǔ", "ù"), pinyinToneVariantsForInput("u", "liu"))
        assertEquals(listOf("ō", "ó", "ǒ", "ò"), pinyinToneVariantsForInput("u", "you"))
        assertEquals(PinyinToneReplacement("mǎ", 2, 1), replacePinyinToneAtCursor("ma", 2, 2, "ǎ"))
        assertEquals(PinyinToneReplacement("xiǎo", 4, 2), replacePinyinToneAtCursor("xiao", 4, 4, "ǎ"))
        assertEquals(emptyList<String>(), pinyinToneVariantsForInput("o", "xiao "))
        assertEquals(null, replacePinyinToneAtCursor("ma", 1, 1, "ǎ"))
        assertEquals(null, replacePinyinToneAtCursor("ma", 2, 2, "ǘ"))
        assertEquals(null, replacePinyinToneAtCursor("ma", 1, 2, "ǎ"))
    }

    @Test fun tappingTonePickerAndCombiningDiacriticsProduceValidSingleCharacterQueries() {
        assertTrue(isChinesePinyinTonePickerKey("zh", KeyAction.Text("ǎ")))
        assertFalse(isChinesePinyinTonePickerKey("en", KeyAction.Text("ǎ")))
        assertEquals(listOf("ˉ", "ˊ", "ˇ", "ˋ"), pinyinTonePickerOptions(emptyList()))
        assertEquals(listOf("马", "码"), index.suggest("mǎ"))
        val decomposedCaron = "ma\u030c"
        val decomposedUmlaut = "nu\u0308\u030c"
        assertEquals(listOf("马", "码"), index.suggest(decomposedCaron))
        assertEquals(listOf("女"), index.suggest(decomposedUmlaut))
    }

    @Test fun mappedBinaryIndexMatchesListIndexForExactQueriesLearningAndPages() {
        val records = listOf(
            ChinesePinyinRecord("妈", "ma1"),
            ChinesePinyinRecord("麻", "ma2"),
            ChinesePinyinRecord("马", "ma3"),
            ChinesePinyinRecord("码", "ma3"),
            ChinesePinyinRecord("你", "ni3"),
            ChinesePinyinRecord("泥", "ni2"),
            ChinesePinyinRecord("行", "xing2"),
            ChinesePinyinRecord("行", "hang2"),
            ChinesePinyinRecord("你好", "ni3 hao3"),
        )
        val listIndex = ChinesePinyinIndex(records)
        val mappedIndex = mappedIndex(records)
        val learned = mapOf(suggestionIdentityKey("泥", Lang.ZH) to 9)

        listOf("m", "ma", "ma3", "n", "ní", "xing", "hang2", "nihao", "ni3 hao3", "mab").forEach { input ->
            assertEquals(listIndex.suggest(input), mappedIndex.suggest(input))
            assertEquals(listIndex.suggest(input, learned = learned), mappedIndex.suggest(input, learned = learned))
        }
        assertEquals(listIndex.suggestPage("ma", 0, 7), mappedIndex.suggestPage("ma", 0, 7))
        assertEquals(listIndex.suggestPage("ma", 7, 7), mappedIndex.suggestPage("ma", 7, 7))
        assertEquals(listIndex.selectedSyllableFor("马", "m"), mappedIndex.selectedSyllableFor("马", "m"))
    }

    private fun mappedIndex(records: List<ChinesePinyinRecord>): ChinesePinyinIndex {
        val letters = Array(26) { linkedSetOf<Int>() }
        val bigrams = Array(26 * 26) { linkedSetOf<Int>() }
        val first = linkedMapOf<String, MutableList<Int>>()
        val following = linkedMapOf<ChinesePinyinBinaryReader.FollowingKey, MutableList<Int>>()
        records.forEachIndexed { id, record ->
            val syllables = record.pinyin.split(' ').map { reading ->
                reading.dropLast(1).replace('ü', 'v') to reading.last().digitToInt()
            }
            val flattened = syllables.joinToString("") { it.first }
            letters[flattened.first() - 'a'] += id
            if (flattened.length >= 2) {
                val a = flattened[0] - 'a'
                val b = flattened[1] - 'a'
                bigrams[a * 26 + b] += id
            }
            val characters = record.word.codePoints().toArray().map { String(Character.toChars(it)) }
            first.getOrPut(characters.first()) { mutableListOf() } += id
            characters.zip(syllables).forEach { (character, reading) ->
                following.getOrPut(ChinesePinyinBinaryReader.FollowingKey(character, reading.first, reading.second)) { mutableListOf() } += id
            }
        }
        fun putIds(output: ByteBuffer, ids: Collection<Int>) {
            output.putInt(ids.size)
            ids.forEach(output::putInt)
        }
        val metadataSize = letters.sumOf { 4 + it.size * 4 } + bigrams.sumOf { 4 + it.size * 4 } +
            4 + first.entries.sumOf { 2 + it.key.toByteArray().size + 4 + it.value.size * 4 } +
            4 + following.entries.sumOf {
                2 + it.key.character.toByteArray().size + 2 + it.key.syllable.toByteArray().size + 1 + 4 + it.value.size * 4
            }
        val encoded = records.map { it.word.toByteArray(Charsets.UTF_8) to it.pinyin.toByteArray(Charsets.UTF_8) }
        val offsetsPosition = 32
        val metadataPosition = offsetsPosition + 4 * (records.size + 1)
        val recordsPosition = metadataPosition + metadataSize
        val recordsSize = encoded.sumOf { 4 + it.first.size + it.second.size }
        val buffer = ByteBuffer.allocate(recordsPosition + recordsSize).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0x59435058).putInt(3).putInt(records.size).putInt(offsetsPosition)
            .putInt(metadataPosition).putInt(recordsPosition).putInt(metadataSize).putInt(recordsSize)
        var position = recordsPosition
        encoded.forEach { (word, reading) ->
            buffer.putInt(position)
            position += 4 + word.size + reading.size
        }
        buffer.putInt(position)
        (letters + bigrams).forEach { putIds(buffer, it) }
        buffer.putInt(first.size)
        first.forEach { (key, ids) ->
            val bytes = key.toByteArray()
            buffer.putShort(bytes.size.toShort()).put(bytes)
            putIds(buffer, ids)
        }
        buffer.putInt(following.size)
        following.forEach { (key, ids) ->
            val character = key.character.toByteArray()
            val syllable = key.syllable.toByteArray()
            buffer.putShort(character.size.toShort()).put(character)
                .putShort(syllable.size.toShort()).put(syllable).put(key.tone.toByte())
            putIds(buffer, ids)
        }
        encoded.forEach { (word, reading) ->
            buffer.putShort(word.size.toShort()).putShort(reading.size.toShort()).put(word).put(reading)
        }
        buffer.position(0)
        return ChinesePinyinIndex(ChinesePinyinBinaryReader.fromBuffer(buffer))
    }
}
