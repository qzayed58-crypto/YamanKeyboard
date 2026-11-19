package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationDraftPolicyTest {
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

    @Test fun doesNotClearWhenHostTextCannotBeRead() {
        assertFalse(TranslationDraftPolicy.shouldClearAfterSend(true, "Hello", null, true))
    }
}
