package com.yaman.keyboard.ime

import java.io.File
import java.util.Base64
import org.junit.Test

class TmpExamplesTest {
    private val out = StringBuilder()
    private val global = LocalSuggestionLearningData.GLOBAL_RECENT_WORDS_CONTEXT

    @Test fun printExamples() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/assets").isDirectory }
        val assets = File(root, "app/src/main/assets")
        ArabicFunctionLexicon.current = File(assets, "arabic_function_words.tsv").useLines { lines ->
            ArabicFunctionLexicon.parse(lines, File(assets, "nationalities.tsv").readLines().asSequence())
        }
        try {
            val pool = File(assets, "suggestion_words_ar_pool.txt").readLines()
                .filter { isSuggestionLanguageText(it, Lang.AR) }
            val engine = SuggestionEngine.defaultForTests(arabicWords = pool, arabicNextWords = emptyMap())
            SuggestionEngine.arabicPrefixRuleEnabled = false

            val data = LocalSuggestionLearningData(Lang.AR)
            fun write(sentence: String) {
                var before = ""
                sentence.split(" ").forEach { word ->
                    data.remember(word, before)
                    before += "$word "
                }
            }
            listOf(
                "صليت في المسجد",
                "ذهبت مع أخي إلى المطعم",
                "ذهبت إلى المدرسة",
                "ذهبت إلى السوق",
                "أرسل لي المبلغ",
                "السلام عليكم ورحمة الله",
            ).forEach(::write)

            fun show(title: String, before: String, learned: LocalSuggestionLearningData = data) {
                val prefix = suggestionPrefix(before, Lang.AR)
                val context = if (prefix.isEmpty()) before else before.dropLast(prefix.length)
                val keys = suggestionContextKeys(suggestionContextWords(context, Lang.AR), Lang.AR)
                val recent = buildMap<String, List<String>> {
                    put(global, learned.recentWords.toList())
                    keys.forEach { k -> learned.recentNextWords[k]?.let { put(k, it.toList()) } }
                }
                val next = buildMap<String, Map<String, Int>> {
                    keys.forEach { k -> learned.nextWords[k]?.let { put(k, it.toMap()) } }
                }
                val prefixWords = if (prefix.isEmpty()) emptyList() else learned.wordsForPrefix(prefix)
                val suggested = engine.suggest(
                    prefix = prefix, beforeWord = context, learnedNextWords = next, language = Lang.AR,
                    learnedRecentNextWords = recent, learnedRecentWords = learned.recentWords.toList(),
                    maxSuggestions = 7, learnedPrefixWords = prefixWords,
                )
                val ordered = engine.orderByRecency(suggested, prefix, context, Lang.AR, recent, prefixWords, 7)
                val all = engine.fillSuggestions(ordered, prefix, context, Lang.AR, 7)
                val mine = learned.words.keys.toSet()
                out.appendLine("## $title | [$before]")
                out.appendLine("list=" + all.joinToString(" , ") { if (it in mine) "$it*" else it })
            }

            show("A", "ذهبت إلى ")
            show("B", "ذهبت إلى الم")
            show("C", "ذهبت مع أخي إلى ")
            show("D", "الم")
            show("E", "شفت ")
            show("F", "السلام ")
            show("G", "قغضظ")
            show("H", "ذهبت إلى ال")
            write("ذهبت إلى المدرسة")
            show("I-after-rewriting-school", "ذهبت إلى ")
            write("شاهدت المباراة")
            show("J-after-match-B", "ذهبت إلى الم")
            val fresh = LocalSuggestionLearningData(Lang.AR)
            show("K-new-user-space", "ذهبت إلى ", fresh)
            show("L-new-user-typing", "الم", fresh)
        } finally {
            ArabicFunctionLexicon.current = null
        }
        println("SIMB64:" + Base64.getEncoder().encodeToString(out.toString().toByteArray(Charsets.UTF_8)))
    }
}
