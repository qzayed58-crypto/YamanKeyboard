package com.yaman.keyboard.ime

/** Conservative local filter for obvious credentials before text enters learned/synced suggestions. */
internal object LearningPrivacyPolicy {
    private val credentialAssignment = Regex(
        """(?is)\b(?:api[ _-]?key|password|passwd|passphrase|secret|private[ _-]?key|client[ _-]?secret|access[ _-]?token|auth[ _-]?token|refresh[ _-]?token|token|bearer|credential|authorization|otp|pin|passcode|verification[ _-]?code|security[ _-]?code|login[ _-]?code)\b\s*(?:(?:is|equals)\s+|[:=]\s*)[^,;\n]{1,256}""",
    )
    private val bearerCredential = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
    private val knownApiKey = Regex(
        """(?i)\b(?:AIza[0-9A-Z_-]{20,}|sk-[A-Z0-9_-]{16,}|gh[pousr]_[A-Z0-9]{20,}|github_pat_[A-Z0-9_]{20,})\b""",
    )
    private val longTokenCandidate = Regex("""\b[A-Za-z0-9_+/-]{18,}={0,2}\b""")
    private val longAlphabeticCandidate = Regex("""\b[A-Za-z]{16,}\b""")

    fun sanitizeForLearning(text: String): String {
        var result = text
            .replace(credentialAssignment, " ")
            .replace(bearerCredential, " ")
            .replace(knownApiKey, " ")
        result = longTokenCandidate.replace(result) { match ->
            val token = match.value
            val hasLower = token.any(Char::isLowerCase)
            val hasUpper = token.any(Char::isUpperCase)
            val hasDigit = token.any(Char::isDigit)
            val hasSymbol = token.any { it in "_+-/=" }
            if ((hasLower && hasUpper && hasDigit) || (hasDigit && token.length >= 18) ||
                (hasDigit && hasSymbol && token.length >= 14)) " " else token
        }
        result = longAlphabeticCandidate.replace(result) { match ->
            val token = match.value
            val hasLower = token.any(Char::isLowerCase)
            val hasInternalUpper = token.drop(1).any(Char::isUpperCase)
            if ((hasLower && hasInternalUpper) || token.length >= 24) " " else token
        }
        return result
    }

    fun containsCredentialLikeText(text: String): Boolean =
        sanitizeForLearning(text).let { sanitized ->
            sanitized.length < text.length && text.isNotBlank()
        }
}
