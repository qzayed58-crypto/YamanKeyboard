package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationProgressUiTest {
    @Test fun detectingAndTranslatingProgressLabelsAreHidden() {
        assertEquals("", translationProgressStatusForDisplay("detecting"))
        assertEquals("", translationProgressStatusForDisplay("translating"))
    }

    @Test fun nonProgressStatusTextIsPreserved() {
        assertEquals("Translation unavailable", translationProgressStatusForDisplay("Translation unavailable"))
    }
}
