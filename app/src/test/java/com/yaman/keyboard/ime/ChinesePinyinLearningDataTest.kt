package com.yaman.keyboard.ime

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChinesePinyinLearningDataTest {
    @Test fun initialChineseDefaultsContainFourChoicesWithOnlyTheRequestedGreetingException() {
        assertEquals(listOf("我", "你", "他", "你好"), ChinesePinyinLearningData.INITIAL_SUGGESTIONS)
    }

    @Test fun pluralSuffixIsOnlyDefaultAfterItsThreePronounContexts() {
        val expected = listOf("们", "很", "是", "不", "没", "爱", "去")
        listOf("我", "你", "他").forEach { context ->
            assertEquals(expected, ChinesePinyinLearningData.defaultSuggestionsForContext(context))
        }
        assertFalse(ChinesePinyinLearningData.defaultSuggestionsForContext("你好").contains("们"))
        val learning = ChinesePinyinLearningData()
        assertTrue(learning.suggestionsForContext("我").containsAll(listOf("爱", "去")))
        assertEquals(0, JSONObject(learning.serialize()).getJSONObject("contexts").length())
        assertTrue(learning.rememberContextChoice("我", "们"))
        assertFalse(learning.rememberContextChoice("你好", "们"))
        assertTrue(learning.completeSentence())
        assertEquals(0, JSONObject(learning.serialize()).getJSONObject("contexts").length())
        assertTrue(learning.rememberContextChoice("我", "们"))
        assertTrue(learning.completeSentence())
        assertEquals("们", JSONObject(learning.serialize()).getJSONObject("contexts").getJSONObject("我").keys().next())
    }

    @Test fun contextChoicesReplaceFallbacksGraduallyAndStaySeparateByContext() {
        val learning = ChinesePinyinLearningData()
        assertTrue(learning.rememberContextChoice("我", "不"))
        assertTrue(learning.completeSentence())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("我"), learning.suggestionsForContext("我"))
        assertTrue(learning.rememberContextChoice("我", "不"))
        assertTrue(learning.completeSentence())
        assertEquals(listOf("不", "们", "很", "是", "没", "爱", "去"), learning.suggestionsForContext("我"))
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("你"), learning.suggestionsForContext("你"))
        assertTrue(learning.rememberContextChoice("我", "很"))
        assertTrue(learning.completeSentence())
        assertEquals(listOf("很", "不", "们", "是", "没", "爱", "去"), learning.suggestionsForContext("我"))
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("好"), learning.suggestionsForContext("好"))
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals("甲", learning.suggestionsForContext("好").first())
        assertEquals("们", learning.suggestionsForContext("你").first())
    }

    @Test fun onlyTheLastChoiceInOneSentenceCountsAndTheSecondSentenceCanCompleteAfterRestart() {
        val learning = ChinesePinyinLearningData()
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.rememberContextChoice("好", "乙"))
        assertTrue(learning.completeSentence())
        assertTrue(learning.suggestionsForContext("好", fallback = emptyList()).isEmpty())

        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(learning.serialize()))
        assertTrue(restored.rememberContextChoice("好", "乙"))
        assertTrue(restored.completeSentence())
        assertEquals(listOf("乙"), restored.suggestionsForContext("好", fallback = emptyList()))
    }

    @Test fun discardedSentenceDoesNotCountTowardTheSecondContextOccurrence() {
        val learning = ChinesePinyinLearningData()
        assertTrue(learning.rememberContextChoice("好", "甲"))
        learning.discardPendingSentence()
        assertFalse(learning.completeSentence())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("好"), learning.suggestionsForContext("好"))

        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("好"), learning.suggestionsForContext("好"))
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals("甲", learning.suggestionsForContext("好").first())
    }

    @Test fun contextLearningAcceptsOnlyTheLastSingleHanziKey() {
        val learning = ChinesePinyinLearningData()
        assertFalse(learning.rememberContextChoice("你好", "甲"))
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("你好"), learning.suggestionsForContext("你好"))
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("好"), learning.suggestionsForContext("好"))
        assertTrue(learning.rememberContextChoice("好", "甲"))
        assertTrue(learning.completeSentence())
        assertEquals("甲", learning.suggestionsForContext("好").first())

        val malformedContext = JSONObject().put(
            "contexts",
            JSONObject().put("你好", JSONObject().put("甲", 1)),
        )
        assertTrue(learning.load(malformedContext.toString()))
        assertFalse(JSONObject(learning.serialize()).getJSONObject("contexts").has("你好"))
    }

    @Test fun contextHistoryKeepsTheLatestSevenAndSurvivesLocalSerialization() {
        val learning = ChinesePinyinLearningData()
        val selected = listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛")
        selected.forEach {
            assertTrue(learning.rememberContextChoice("好", it))
            assertTrue(learning.completeSentence())
        }
        assertEquals(selected.takeLast(7).asReversed(), learning.suggestionsForContext("好"))

        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(learning.serialize()))
        assertEquals(selected.takeLast(7).asReversed(), restored.suggestionsForContext("好"))
    }

    @Test fun selectedSingleHanziChoicesAreRememberedByPinyinAndPromotedLocally() {
        val learning = ChinesePinyinLearningData()

        assertTrue(learning.rememberChoice("ma", "马"))
        assertTrue(learning.rememberChoice("ma", "妈"))
        assertTrue(learning.rememberChoice("ma", "马"))

        assertEquals(listOf("马", "妈"), learning.wordsFor("ma"))
        assertEquals(listOf("马", "妈"), learning.wordsFor("mǎ"))
    }

    @Test fun aChosenSecondSyllableIsRememberedAgainstItsFirstSyllable() {
        val learning = ChinesePinyinLearningData()

        assertTrue(learning.rememberNextSyllable("ma", "shang4", "上"))

        assertEquals(ChinesePinyinNextChoice("shang4", "上"), learning.preferredNextSyllable("ma"))
        assertEquals(ChinesePinyinNextChoice("shang4", "上"), learning.preferredNextSyllable("mǎ"))
    }

    @Test fun localCharacterChoicesAndSyllableContextSurviveSerialization() {
        val learning = ChinesePinyinLearningData()
        learning.rememberChoice("ma", "马")
        learning.rememberNextSyllable("ma", "shang4", "上")

        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(learning.serialize()))

        assertEquals(listOf("马"), restored.wordsFor("ma"))
        assertEquals(ChinesePinyinNextChoice("shang4", "上"), restored.preferredNextSyllable("ma"))
    }

    @Test fun malformedPinyinAndNonChineseWordsAreNeverLearned() {
        val learning = ChinesePinyinLearningData()

        assertFalse(learning.rememberChoice("@", "马"))
        assertFalse(learning.rememberChoice("ma", "hello"))
        assertFalse(learning.rememberChoice("ma", "马上"))
        assertFalse(learning.rememberNextSyllable("ma", "shang", "上课"))
        assertTrue(learning.wordsFor("ma").isEmpty())
        assertEquals(null, learning.preferredNextSyllable("ma"))
    }

    @Test fun excludedChineseChoicesNeverEnterPersistentPinyinContext() {
        val exclusion = ArabicWordExclusionPolicy.fromEntries(listOf("测试专用词", "好"))
        val learning = ChinesePinyinLearningData(wordExclusionPolicy = { exclusion })

        assertFalse(learning.rememberChoice("ni", "测试专用词"))
        assertFalse(learning.rememberNextSyllable("ni", "hao3", "好"))
        val serialized = learning.serialize()

        assertFalse(serialized.contains("测试专用词"))
        assertFalse(serialized.contains("好"))
        assertTrue(learning.wordsFor("ni").isEmpty())
    }

    @Test fun clearingLocalLearningCreatesATombstoneThatSurvivesSerialization() {
        val learning = ChinesePinyinLearningData()
        learning.rememberChoice("ma", "马")
        learning.rememberContextChoice("我", "们")
        learning.clear()

        val serialized = learning.serialize()
        assertTrue(JSONObject(serialized).getLong("clearedAt") > 0)
        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(serialized))
        assertTrue(restored.wordsFor("ma").isEmpty())
        assertEquals(ChinesePinyinLearningData.defaultSuggestionsForContext("我"), restored.suggestionsForContext("我"))
    }

    @Test fun malformedCountsAreRejectedAndRecentChoicesWinWhenStorageIsCapped() {
        val choices = JSONObject()
        repeat(10) { index ->
            choices.put(String(Character.toChars(0x4e00 + index)), index + 1)
        }
        choices.put("文", "not-a-count")
        val words = JSONObject().put("ma", choices)
        repeat(260) { index ->
            val key = "a" + ('a' + index / 676) + ('a' + index / 26 % 26) + ('a' + index % 26)
            words.put(key, JSONObject().put("中", index + 1))
        }
        val learning = ChinesePinyinLearningData()

        assertTrue(learning.load(JSONObject().put("words", words).put("next", JSONObject()).toString()))

        val retained = JSONObject(learning.serialize()).getJSONObject("words")
        val retainedMa = retained.getJSONObject("ma")
        assertEquals(256, retained.length())
        assertEquals(7, retainedMa.length())
        assertFalse(retainedMa.has(String(Character.toChars(0x4e00))))
        assertTrue(retainedMa.has(String(Character.toChars(0x4e09))))
    }
}
