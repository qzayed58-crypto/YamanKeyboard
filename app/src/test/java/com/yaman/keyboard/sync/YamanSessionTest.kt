package com.yaman.keyboard.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YamanSessionTest {
    @Test fun sessionCarriesOnlyRequiredIdentityAndTokens() {
        val value = YamanSession("uid", "access", "refresh", "a@example.com")
        assertEquals("uid", value.userId)
        assertEquals("access", value.accessToken)
        assertEquals("refresh", value.refreshToken)
        assertEquals("a@example.com", value.email)
    }

    @Test fun unavailableSyncIsNotReportedAsComplete() {
        assertTrue(YamanSync.UNAVAILABLE_STATUS.contains("غير متاحة"))
        assertTrue(!YamanSync.UNAVAILABLE_STATUS.contains("اكتملت"))
    }

    @Test fun sessionContractKeepsFourFieldsAndSupportsTokenReplacement() {
        val old = YamanSession("uid", "old-access", "old-refresh", "a@example.com")
        val updated = old.copy(accessToken = "new-access", refreshToken = "new-refresh")
        assertEquals("uid", updated.userId)
        assertEquals("a@example.com", updated.email)
        assertEquals("new-access", updated.accessToken)
        assertEquals("new-refresh", updated.refreshToken)
        assertEquals("old-access", old.accessToken)
    }

    @Test fun logoutOwnershipSurvivesTokenRefreshButRejectsDifferentAccount() {
        val expected = YamanSession("uid-a", "old-access", "old-refresh", "a@example.com")
        val refreshed = expected.copy(accessToken = "new-access", refreshToken = "new-refresh")
        val otherAccount = YamanSession("uid-b", "access", "refresh", "b@example.com")
        assertTrue(YamanSync.sameSessionOwner(expected, refreshed))
        assertTrue(!YamanSync.sameSessionOwner(expected, otherAccount))
        assertTrue(!YamanSync.sameSessionOwner(expected, null))
    }
}
