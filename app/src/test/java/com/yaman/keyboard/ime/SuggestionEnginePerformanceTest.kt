package com.yaman.keyboard.ime

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionEnginePerformanceTest {
    @Test fun repeatedLookupsStayFastWithARealCorpusSizedContextMap() {
        val corpus = LinkedHashMap<String, List<String>>(75_001)
        repeat(75_000) { index -> corpus["ctx$index"] = listOf("candidate$index") }
        corpus["كيف"] = listOf("حالك")
        val engine = SuggestionEngine.defaultForTests(
            corpusNextWords = corpus,
            englishNextWords = emptyMap(),
            arabicNextWords = emptyMap(),
            arabicWords = listOf("عام"),
        )

        val started = System.nanoTime()
        repeat(250) {
            assertEquals("حالك", engine.suggest("", "كيف", enabled = false, language = Lang.AR, maxSuggestions = 7).first())
        }
        val elapsedNanos = System.nanoTime() - started

        assertTrue(
            "250 repeated lookups through a 75k-key corpus took ${TimeUnit.NANOSECONDS.toMillis(elapsedNanos)}ms",
            elapsedNanos < TimeUnit.SECONDS.toNanos(3),
        )
    }
}
