package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningPrivacyPolicyTest {
    @Test fun removesCredentialAssignmentsIncludingValuesWithPeriods() {
        val input = "Keep this useful text. API key: AIza0123456789ABCDEFGHIJKLMN.OPQR password = Super.Secret.Value"
        val sanitized = LearningPrivacyPolicy.sanitizeForLearning(input)

        assertTrue(sanitized.contains("Keep this useful text."))
        assertFalse(sanitized.contains("AIza"))
        assertFalse(sanitized.contains("Super.Secret.Value"))
        assertTrue(LearningPrivacyPolicy.containsCredentialLikeText(input))
    }

    @Test fun removesBearerAndKnownProviderTokens() {
        val input = "Bearer ghp_ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 and github_pat_ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val sanitized = LearningPrivacyPolicy.sanitizeForLearning(input)

        assertFalse(sanitized.contains("Bearer"))
        assertFalse(sanitized.contains("ghp_"))
        assertFalse(sanitized.contains("github_pat_"))
        assertTrue(LearningPrivacyPolicy.containsCredentialLikeText(input))
    }

    @Test fun removesLongMixedTokensButPreservesOrdinaryWords() {
        val input = "Please remember this ordinary phrase abcdefghijklmnop123456789 and keep it"
        val sanitized = LearningPrivacyPolicy.sanitizeForLearning(input)

        assertTrue(sanitized.contains("ordinary phrase"))
        assertFalse(sanitized.contains("abcdefghijklmnop123456789"))
        assertFalse(LearningPrivacyPolicy.containsCredentialLikeText("ordinary English words only"))
    }

    @Test fun removesLongUnlabelledAlphabeticSecretsButKeepsOrdinaryProse() {
        val input = "Please keep MySecretPassphrase and correcthorsebatterystaple private, but learn these ordinary words."
        val sanitized = LearningPrivacyPolicy.sanitizeForLearning(input)

        assertTrue(sanitized.contains("Please keep"))
        assertTrue(sanitized.contains("ordinary words"))
        assertFalse(sanitized.contains("MySecretPassphrase"))
        assertFalse(sanitized.contains("correcthorsebatterystaple"))
    }

    @Test fun recognizesCommonSecretLabels() {
        listOf(
            "client_secret=abc.DEF.123",
            "private key: 1234567890abcdef",
            "security code is 843221",
            "login code: 193047",
        ).forEach { sample ->
            assertTrue("Expected to detect a credential in: $sample", LearningPrivacyPolicy.containsCredentialLikeText(sample))
        }
    }
}
