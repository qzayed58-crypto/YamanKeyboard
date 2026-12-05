package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class EnabledLanguagePopupPresentationTest {
    @Test fun arabicSystemLanguageShowsOnlyEnabledNamesInTheirSavedOrder() {
        assertEquals(
            listOf(
                EnabledLanguagePopupItem("ar", "العربية"),
                EnabledLanguagePopupItem("fr", "الفرنسية"),
                EnabledLanguagePopupItem("zh", "الصينية"),
            ),
            enabledLanguagePopupItems(listOf("ar", "fr", "zh"), "ar-SA"),
        )
    }

    @Test fun englishSystemLanguageShowsEnglishNamesInTheirSavedOrder() {
        assertEquals(
            listOf(
                EnabledLanguagePopupItem("id", "Indonesian"),
                EnabledLanguagePopupItem("en", "English"),
            ),
            enabledLanguagePopupItems(listOf("id", "en"), "en-US"),
        )
    }
}
