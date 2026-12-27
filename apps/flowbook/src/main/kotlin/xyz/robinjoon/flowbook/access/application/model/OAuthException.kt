package xyz.robinjoon.flowbook.access.application.model

/** [error]는 RFC 6749, RFC 7591, RFC 8707이 정한 오류 코드다. */
class OAuthException(
    val error: String,
    description: String,
    cause: Throwable? = null,
) : RuntimeException(description, cause)
