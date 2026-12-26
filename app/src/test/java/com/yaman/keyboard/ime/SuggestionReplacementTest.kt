package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionReplacementTest {
    @Test fun replacesOneTwoAndLongerTypedArabicPrefixesAndAddsOnlyASpace() {
        listOf("ع", "عل", "علي").forEach { prefix ->
            val plan = suggestionReplacementPlan(prefix, "", "على")
            assertEquals(prefix, plan.prefix)
            assertEquals(0, plan.contextBefore.length)
            assertEquals("على ", plan.textToCommit)
        }
    }

    @Test fun trailingAutoSpaceIsSplitForItsOwnCommitAfterTheWord() {
        // المسافة التلقائية تُدرج وحدها بعد الكلمة حتى لا يبتلعها
        // المحرر داخل نص استبدال منطقة التأليف.
        assertEquals("على" to true, splitSuggestionTrailingSpace("على "))
        assertEquals("coffee" to true, splitSuggestionTrailingSpace("coffee "))
        assertEquals("🇾🇪" to true, splitSuggestionTrailingSpace("🇾🇪 "))
        // بلا مسافة أخيرة لا شيء يُدرج بعدها: إعادة استعمال مسافة
        // موجودة بعد المؤشر، والصينية واليابانية بلا مسافة أصلاً.
        assertEquals("على" to false, splitSuggestionTrailingSpace("على"))
        assertEquals("马" to false, splitSuggestionTrailingSpace("马"))
        assertEquals("漢字" to false, splitSuggestionTrailingSpace("漢字"))
        // المسافة البادئة وحدها ليست مسافة أخيرة تُفصل.
        assertEquals(" بك" to true, splitSuggestionTrailingSpace(" بك "))
        assertEquals(" " to false, splitSuggestionTrailingSpace(" "))
    }

    @Test fun japaneseSuggestionReplacementAddsNoSpacesAndUsesTheAcceptedWordBoundary() {
        val state = JapaneseSuggestionInputState()
        state.recordAccepted("前", "今日")
        val before = "前今日か"
        val query = state.query(before)!!
        val plan = suggestionReplacementPlan(before, "", "漢字", Lang.JA, query)

        assertEquals("か", plan.prefix)
        assertEquals("前今日", plan.contextBefore)
        assertEquals("漢字", plan.textToCommit)
        assertFalse(plan.textToCommit.contains(' '))
    }

    @Test fun replacesOnlyTheCurrentSearchWordAndKeepsSurroundingText() {
        val text = "search for c tomorrow"
        val cursor = "search for c".length
        val replacement = replaceSuggestionWordInText(text, cursor, cursor, "coffee")
        assertEquals("search for coffee tomorrow", replacement.text)
        assertEquals("search for coffee".length, replacement.cursor)
    }

    @Test fun replacesTheWholeCurrentWordWhenTheCursorIsInsideIt() {
        val text = "I chose color today"
        val cursor = "I chose col".length
        val replacement = replaceSuggestionWordInText(text, cursor, cursor, "colour")
        assertEquals("I chose colour today", replacement.text)
        assertEquals("I chose colour".length, replacement.cursor)
    }

    @Test fun googleSearchSuggestionReplacesOnlyTheCurrentWordAndAddsOneSpace() {
        val text = "search for c"
        val replacement = replaceGoogleSearchSuggestionAtCursor(text, text.length, text.length, "coffee")
        assertEquals("search for coffee ", replacement.text)
        assertEquals(replacement.text.length, replacement.cursor)
    }

    @Test fun googleSearchSuggestionReusesFollowingSpaceAndPreservesTheSuffix() {
        val text = "search for c tomorrow"
        val cursor = "search for c".length
        val replacement = replaceGoogleSearchSuggestionAtCursor(text, cursor, cursor, "coffee")
        assertEquals("search for coffee tomorrow", replacement.text)
        assertEquals("search for coffee ".length, replacement.cursor)
    }

    @Test fun googleSearchSuggestionReplacesOnlyAnExplicitSelection() {
        val text = "keep selected rest"
        val start = "keep ".length
        val end = "keep selected".length
        val replacement = replaceGoogleSearchSuggestionAtCursor(text, start, end, "choice")
        assertEquals("keep choice rest", replacement.text)
        assertEquals("keep choice ".length, replacement.cursor)
    }

    @Test fun googleSearchSuggestionCanTargetTheActiveComposingRegion() {
        val text = "keep typing suffix"
        val composingStart = "keep ".length
        val composingEnd = "keep typing".length
        val range = googleSearchSuggestionRange(
            textLength = text.length,
            selectionStart = composingEnd,
            selectionEnd = composingEnd,
            composingStart = composingStart,
            composingEnd = composingEnd,
        )
        assertEquals(composingStart to composingEnd, range)
        val replacement = replaceGoogleSearchSuggestionAtCursor(text, range.first, range.second, "chosen")
        assertEquals("keep chosen suffix", replacement.text)
        assertEquals("keep chosen ".length, replacement.cursor)
    }

    @Test fun anExplicitSelectionChangesOnlyThatSelection() {
        val replacement = replaceSuggestionWordInText("one two three", 4, 7, "second")
        assertEquals("one second three", replacement.text)
        assertEquals("one second".length, replacement.cursor)
    }

    @Test fun replacesAWholePrefixLongerThanTheOldCursorWindow() {
        val prefix = "ع".repeat(256)
        val plan = suggestionReplacementPlan("قبل $prefix", "", "على")
        assertEquals(prefix.length, plan.prefixLength)
        assertEquals("قبل ", plan.contextBefore)
        assertEquals("على ", plan.textToCommit)
    }

    @Test fun usesAnExistingFollowingSpaceInsteadOfAddingADuplicate() {
        val plan = suggestionReplacementPlan("ع", " rest", "على")
        assertEquals("على", plan.textToCommit)
    }

    @Test fun chinesePinyinStaysVisibleUntilAChineseSuggestionIsChosen() {
        val typed = "你好ma"
        assertEquals("ma", suggestionPrefix(typed, Lang.ZH))

        val chosen = suggestionReplacementPlan(typed, "", "马", Lang.ZH)
        assertEquals("你好", chosen.contextBefore)
        assertEquals("ma", chosen.prefix)
        assertEquals("马", chosen.textToCommit)
    }

    @Test fun chinesePinyinReplacementIncludesATypedTrailingSyllableSeparator() {
        val plan = suggestionReplacementPlan("你好ma ", "", "马", Lang.ZH)

        assertEquals("ma ", plan.prefix)
        assertEquals("你好", plan.contextBefore)
        assertEquals("马", plan.textToCommit)
    }

    @Test fun chineseContinuationReplacesItsFirstCharacterInsteadOfRepeatingIt() {
        val plan = chineseContinuationReplacementPlan("你好马", "马", "马上")
        assertEquals(SuggestionReplacementPlan("马", "你好", "马上"), plan)
        assertEquals(null, chineseContinuationReplacementPlan("你好马sh", "马", "马上"))
    }

    @Test fun indonesianPrefixAndContinuationKeepHyphenatedWordsTogether() {
        assertEquals("buku-bu", suggestionPrefix("saya menulis buku-bu", Lang.ID))
        assertTrue(suggestionContextMayContinueWord("-buku", Lang.ID))
        val plan = suggestionReplacementPlan("buku-bu", "", "buku-buku", Lang.ID)
        assertEquals("buku-bu", plan.prefix)
        assertEquals("", plan.contextBefore)
        assertEquals("buku-buku ", plan.textToCommit)
    }

    @Test fun frenchAndSpanishPrefixesKeepHyphensInsideTheCurrentWord() {
        assertEquals("après-m", suggestionPrefix("un après-m", Lang.FR))
        assertEquals("guarda-r", suggestionPrefix("un guarda-r", Lang.ES))
        assertTrue(suggestionContextMayContinueWord("-midi", Lang.FR))
        assertTrue(suggestionContextMayContinueWord("‑midi", Lang.FR))
        assertTrue(suggestionContextMayContinueWord("-ropa", Lang.ES))

        val plan = suggestionReplacementPlan("après-m", "", "après-midi", Lang.FR)
        assertEquals("après-m", plan.prefix)
        assertEquals("", plan.contextBefore)
        assertEquals("après-midi ", plan.textToCommit)

        val text = "après-m demain"
        val cursor = "après-m".length
        assertEquals("après-midi demain", replaceSuggestionWordInText(text, cursor, cursor, "après-midi").text)
    }

    @Test fun keepsContextWhenSuggestingAtAWordBoundaryAndSeparatesTheSuggestion() {
        val plan = suggestionReplacementPlan("مرحبا ", "", "بك")
        assertEquals("", plan.prefix)
        assertEquals("مرحبا ", plan.contextBefore)
        assertEquals("بك ", plan.textToCommit)
        assertTrue(!plan.textToCommit.contains('،') && !plan.textToCommit.contains(','))
    }

    @Test fun aiSuggestionsReplaceOnlyTheCurrentWordAndKeepEarlierWordsAcrossSelections() {
        val firstDraft = "أريد مساعدة م"
        val first = replaceAiSuggestionAtCursor(firstDraft, firstDraft.length, firstDraft.length, "مناسبة")
        assertEquals("أريد مساعدة مناسبة ", first.text)
        assertEquals(first.text.length, first.cursor)

        val nextDraft = first.text.substring(0, first.cursor) + "غد"
        val second = replaceAiSuggestionAtCursor(nextDraft, nextDraft.length, nextDraft.length, "غدًا")
        assertEquals("أريد مساعدة مناسبة غدًا ", second.text)
        assertEquals(second.text.length, second.cursor)
        assertTrue(!second.text.contains('،') && !second.text.contains(','))
    }

    @Test fun aiSuggestionReplacesOnlyTheWordAtTheCaretAndReusesItsFollowingSpace() {
        val draft = "Please write we tomorrow"
        val cursor = "Please write we".length
        val replacement = replaceAiSuggestionAtCursor(draft, cursor, cursor, "weather")
        assertEquals("Please write weather tomorrow", replacement.text)
        assertEquals("Please write weather ".length, replacement.cursor)
    }
}
