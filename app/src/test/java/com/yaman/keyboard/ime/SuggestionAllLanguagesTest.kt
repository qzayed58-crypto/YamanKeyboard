package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

/** أسلوب الاقتراح نفسه لكل اللغات: الأحدث في هذا السياق أولاً والباقي كلمات عامة. */
class SuggestionAllLanguagesTest {
    private val engine = SuggestionEngine.defaultForTests()

    private fun bar(data: LocalSuggestionLearningData, language: Lang, before: String): List<String> {
        val ordered = engine.orderByRecency(
            emptyList(), "", before, language,
            data.recentNextWords.mapValues { it.value.toList() }, emptyList(), 7,
        )
        return engine.fillSuggestions(ordered, "", before, language, 7)
    }

    @Test fun spacedLanguages() {
        listOf(
            Triple(Lang.EN, "how", listOf("are", "about", "much")),
            Triple(Lang.TR, "nasıl", listOf("gidiyor", "oldu", "yani")),
            Triple(Lang.ID, "apa", listOf("kabar", "saja", "lagi")),
            Triple(Lang.KO, "내일", listOf("날씨", "저녁", "아침")),
            Triple(Lang.FR, "comment", listOf("allez", "faire", "vous")),
            Triple(Lang.ES, "como", listOf("estas", "va", "siempre")),
        ).forEach { (language, context, words) ->
            val data = LocalSuggestionLearningData(language)
            words.forEach {
                data.remember(context, "")
                data.remember(it, "$context ")
            }
            val bar = bar(data, language, "$context ")
            assertEquals(language.id, words.reversed(), bar.take(3))
            assertEquals(language.id, 7, bar.size)
        }
    }

    @Test fun chineseAndJapaneseUseTheCharactersBefore() {
        listOf(
            Triple(Lang.ZH, "我", listOf("很", "不", "爱")),
            Triple(Lang.JA, "私", listOf("の", "は", "を")),
        ).forEach { (language, context, words) ->
            val data = LocalSuggestionLearningData(language)
            words.forEach { data.rememberChoice(it, context) }
            val bar = bar(data, language, context)
            assertEquals(language.id, words.reversed(), bar.take(3))
            assertEquals(language.id, 7, bar.size)
        }
    }
}
