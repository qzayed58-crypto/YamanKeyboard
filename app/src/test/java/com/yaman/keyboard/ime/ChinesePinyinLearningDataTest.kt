package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class ChinesePinyinLearningDataTest {
    @Test fun selectedWordIsRememberedByPinyinAndPromotedToTheFrontOfPersonalChoices() {
        val learning = ChinesePinyinLearningData()

        assertTrue(learning.rememberChoice("ma", "马"))
        assertTrue(learning.rememberChoice("ma", "马上"))

        assertEquals(listOf("马上", "马"), learning.wordsFor("ma"))
        assertEquals(listOf("马上", "马"), learning.wordsFor("mǎ"))
    }

    @Test fun aChosenSecondSyllableIsRememberedAgainstItsFirstSyllable() {
        val learning = ChinesePinyinLearningData()

        assertTrue(learning.rememberNextSyllable("ma", "shang4", "上"))

        assertEquals(ChinesePinyinNextChoice("shang4", "上"), learning.preferredNextSyllable("ma"))
        assertEquals(ChinesePinyinNextChoice("shang4", "上"), learning.preferredNextSyllable("mǎ"))
    }

    @Test fun recentFullWordAndSyllableSequenceSurviveSerialization() {
        val learning = ChinesePinyinLearningData()
        learning.rememberChoice("ma", "马上")
        learning.rememberNextSyllable("ma", "shang4", "上")

        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(learning.serialize()))

        assertEquals(listOf("马上"), restored.wordsFor("ma"))
        assertEquals(ChinesePinyinNextChoice("shang4", "上"), restored.preferredNextSyllable("ma"))
    }

    @Test fun malformedPinyinAndNonChineseWordsAreNeverLearned() {
        val learning = ChinesePinyinLearningData()

        assertFalse(learning.rememberChoice("@", "马上"))
        assertFalse(learning.rememberChoice("ma", "hello"))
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

    @Test fun clearingLearningCreatesASyncTombstoneThatSurvivesSerialization() {
        val learning = ChinesePinyinLearningData()
        learning.rememberChoice("ma", "马上")
        learning.clear()

        val serialized = learning.serialize()
        assertTrue(JSONObject(serialized).getLong("clearedAt") > 0)
        val restored = ChinesePinyinLearningData()
        assertFalse(restored.load(serialized))
        assertTrue(restored.wordsFor("ma").isEmpty())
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
