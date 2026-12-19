package com.yaman.keyboard.ime

import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ColdStartTimingDiagTest {
    @Test fun measure() {
        var root = File("").absoluteFile
        while (!File(root, "app/src/main/assets").exists()) root = root.parentFile
        val assets = File(root, "app/src/main/assets")
        val sb = StringBuilder("TIMINGS(ms): ")
        fun <T> t(name: String, block: () -> T): T {
            val s = System.nanoTime(); val r = block()
            sb.append("$name=${(System.nanoTime() - s) / 1_000_000}; "); return r
        }
        val pool = t("readPool") { File(assets, "suggestion_words_ar_pool.txt").readLines(Charsets.UTF_8) }
        t("engine_cold") { SuggestionEngine.defaultForTests(arabicWords = pool) }
        t("engine_warm") { SuggestionEngine.defaultForTests(arabicWords = pool) }
        val next = File(assets, "next_words_ar_corpus.json")
        t("readCorpusJson") { org.json.JSONObject(next.readText(Charsets.UTF_8)) }
        t("emptyEngine") { SuggestionEngine.defaultForTests() }
        sb.append("assetsMB=").append(assets.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1_000_000)
        fail(sb.toString())
    }
}
