package xyz.robinjoon.flowbook.access.domain

import java.security.MessageDigest
import java.util.HexFormat

/** 토큰과 코드는 SHA-256으로만 저장한다. 원문이 32바이트 난수라서 솔트가 없어도 되돌릴 수 없다. */
@JvmInline
value class TokenHash(
    val value: String,
) {
    init {
        if (!pattern.matches(value)) throw InvalidAccessException("a token hash is 64 lowercase hex digits")
    }

    override fun toString(): String = value

    companion object {
        private val pattern = Regex("[0-9a-f]{64}")

        fun of(secret: String): TokenHash =
            TokenHash(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray())))
    }
}
