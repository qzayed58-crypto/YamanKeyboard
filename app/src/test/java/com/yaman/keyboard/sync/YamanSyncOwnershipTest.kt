package com.yaman.keyboard.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YamanSyncOwnershipTest {
    private val session = YamanSession("uid-a", "access-a", "refresh-a", "a@example.com")

    @Test fun workerWriteRequiresSameUidAndExactTokenGeneration() {
        assertTrue(YamanSync.workerWriteAllowed(session, session, "uid-a", "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, null, "uid-a", "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, session.copy(userId = "uid-b"), "uid-a", "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, session.copy(accessToken = "rotated"), "uid-a", "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, session.copy(refreshToken = "rotated"), "uid-a", "uid-a"))
    }

    @Test fun workerWriteRequiresExpectedLocalOwner() {
        assertFalse(YamanSync.workerWriteAllowed(session, session, null, "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, session, "uid-b", "uid-a"))
        assertFalse(YamanSync.workerWriteAllowed(session, session, "uid-a", "uid-b"))
    }
}
