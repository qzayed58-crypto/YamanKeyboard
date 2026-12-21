package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackspaceSuggestionPolicyTest {

    @Test fun singleBackspaceKeepsSuggestions() {
        val policy = BackspaceSuggestionPolicy()
        assertFalse(policy.onBackspace(0L))
        assertFalse(policy.isSuppressed(0L))
    }

    @Test fun moreThanThreePerSecondSuppressesUntilHalfSecondAfterLast() {
        val policy = BackspaceSuggestionPolicy()
        assertFalse(policy.onBackspace(0L))
        assertFalse(policy.onBackspace(100L))
        assertFalse(policy.onBackspace(200L))
        // الرابعة في الثانية نفسها: تتوقف الاقتراحات.
        assertTrue(policy.onBackspace(300L))
        assertTrue(policy.isSuppressed(799L))
        assertFalse(policy.isSuppressed(800L))
    }

    @Test fun heldDeleteKeepsSuppressingAndOtherKeyResumes() {
        val policy = BackspaceSuggestionPolicy()
        var now = 0L
        repeat(20) {
            policy.onBackspace(now)
            now += 50L
        }
        assertTrue(policy.isSuppressed(now))
        policy.onOtherKey()
        assertFalse(policy.isSuppressed(now))
    }
}
