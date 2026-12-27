package xyz.robinjoon.flowbook.access.domain.authorization

import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import java.security.MessageDigest
import java.util.Base64

/** S256만 받는다. plain은 challenge를 본 사람이 그대로 verifier로 쓸 수 있다. */
@JvmInline
value class PkceChallenge(
    val value: String,
) {
    init {
        if (!challengePattern.matches(value)) throw InvalidAccessException("code_challenge must be a base64url SHA-256 of 43 characters")
    }

    fun matches(verifier: String): Boolean {
        if (!verifierPattern.matches(verifier)) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest) == value
    }

    private companion object {
        val challengePattern = Regex("[A-Za-z0-9_-]{43}")
        val verifierPattern = Regex("[A-Za-z0-9._~-]{43,128}")
    }
}
