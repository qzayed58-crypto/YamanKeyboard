package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ChineseLanguagePackPolicyTest {
    @Test fun chineseIsAvailableOnlyAfterItsPackIsInstalledAndFollowsOtherOptionalLanguages() {
        assertEquals(
            listOf(Lang.EN.id, Lang.AR.id),
            ChineseLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = false,
                indonesianInstalled = false,
                chineseInstalled = false,
            ),
        )
        assertEquals(
            listOf(Lang.EN.id, Lang.AR.id, Lang.ZH.id),
            ChineseLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = false,
                indonesianInstalled = false,
                chineseInstalled = true,
            ),
        )
        assertEquals(
            listOf(Lang.EN.id, Lang.AR.id, Lang.TR.id, Lang.ID.id, Lang.ZH.id),
            ChineseLanguagePackPolicy.availableLanguageIds(
                turkishInstalled = true,
                indonesianInstalled = true,
                chineseInstalled = true,
            ),
        )
    }
}
