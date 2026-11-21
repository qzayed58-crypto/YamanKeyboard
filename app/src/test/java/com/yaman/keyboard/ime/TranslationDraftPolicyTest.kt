package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationDraftPolicyTest {
    @Test fun keepsTranslationPanelOpenWhenTheSameEditorRestartsAfterSend() {
        assertTrue(TranslationDraftPolicy.shouldKeepPanelOpen(true, restarting = false, sameEditor = true))
    }

    @Test fun keepsTranslationPanelOpenDuringAnExplicitInputRestart() {
        assertTrue(TranslationDraftPolicy.shouldKeepPanelOpen(true, restarting = true, sameEditor = false))
    }

    @Test fun closesTranslationPanelForANewEditor() {
        assertFalse(TranslationDraftPolicy.shouldKeepPanelOpen(true, restarting = false, sameEditor = false))
    }

    @Test fun keepsTranslationPanelVisibleWhileTheHostMessageFieldOwnsInput() {
        assertTrue(TranslationDraftPolicy.shouldKeepPanelVisibleForHostInput(true, translationInputFocused = false))
    }

    @Test fun doesNotRouteTranslationFieldInputToTheHost() {
        assertFalse(TranslationDraftPolicy.shouldKeepPanelVisibleForHostInput(true, translationInputFocused = true))
    }

    @Test fun keepsDraftBeforeHostSendsTheTranslatedMessage() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", "Hello", true))
    }

    @Test fun clearsDraftWhenHostEmptiesTheSentMessageField() {
        assertTrue(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", "", true))
    }

    @Test fun keepsDraftWhenCursorIsAtStartButTextRemainsAfterIt() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", "H", true))
    }

    @Test fun keepsDraftWhenHostTextIsSelected() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", "", false))
    }

    @Test fun keepsDraftWhenHostContainsOnlyWhitespace() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", " ", true))
    }

    @Test fun keepsDraftWhenTranslationPanelIsClosed() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(false, "Hello", "", true))
    }

    @Test fun keepsDraftWhenThereWasNoTranslatedOutput() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "", "", true))
    }

    @Test fun finishesTranslationDraftAfterDoneHasTranslatedOutput() {
        assertTrue(TranslationDraftPolicy.shouldFinishAfterDone(true, "Hello"))
    }

    @Test fun keepsTranslationDraftWhenDoneHasNoTranslatedOutput() {
        assertFalse(TranslationDraftPolicy.shouldFinishAfterDone(true, " "))
        assertFalse(TranslationDraftPolicy.shouldFinishAfterDone(true, null))
    }

    @Test fun doesNotFinishTranslationDraftWhenPanelIsClosed() {
        assertFalse(TranslationDraftPolicy.shouldFinishAfterDone(false, "Hello"))
    }

    @Test fun clearDeletesOnlyTheExactTranslatedOutputBeforeTheCollapsedCursor() {
        val translated = "ترجمة"
        assertEquals(
            translated.length,
            TranslationDraftPolicy.translationOutputClearLength("source text", translated, translated, hostSelectionCollapsed = true),
        )
    }

    @Test fun clearDoesNotDeleteWhenDraftIsEmptyOutputDoesNotMatchOrHostSelectionIsOpen() {
        assertEquals(0, TranslationDraftPolicy.translationOutputClearLength("", "ترجمة", "ترجمة", hostSelectionCollapsed = true))
        assertEquals(0, TranslationDraftPolicy.translationOutputClearLength("source", "ترجمة", "نص آخر", hostSelectionCollapsed = true))
        assertEquals(0, TranslationDraftPolicy.translationOutputClearLength("source", "ترجمة", "ترجمة", hostSelectionCollapsed = false))
    }

    @Test fun doesNotClearWhenHostTextCannotBeRead() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", null, true))
    }
}
