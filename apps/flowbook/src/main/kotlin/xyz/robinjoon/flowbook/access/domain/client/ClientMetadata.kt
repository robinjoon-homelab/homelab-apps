package xyz.robinjoon.flowbook.access.domain.client

import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import java.util.Collections

@ConsistentCopyVisibility
data class ClientMetadata private constructor(
    val name: String,
    val redirectUris: List<String>,
) {
    init {
        if (name.isBlank() || unreadable.containsMatchIn(name)) {
            throw InvalidAccessException("a client name must not be blank or contain control, direction, or invisible characters")
        }
        RedirectUris.requireValid(redirectUris)
    }

    companion object {
        private const val MAX_NAME_LENGTH = 100

        // 제어, 서식, 줄 구분 문자와 보통 빈칸이 아닌 공백, 그리고 글자로 분류되지만 화면에는 보이지 않는 문자다.
        private val unreadable =
            Regex(
                "[\\p{C}\\p{Z}&&[^ ]]|[\\u034F\\u115F\\u1160\\u17B4\\u17B5\\u180B-\\u180F\\u2800\\u3164\\uFE00-\\uFE0F\\uFFA0\\x{E0100}-\\x{E01EF}]",
            )

        fun of(
            name: String,
            redirectUris: List<String>,
        ): ClientMetadata {
            // 긴 이름은 자르되 두 칸짜리 문자의 앞 절반만 남기지 않는다.
            val shown = name.trim().take(MAX_NAME_LENGTH).trimEnd(Char::isHighSurrogate)
            return ClientMetadata(shown, Collections.unmodifiableList(redirectUris.toList()))
        }
    }
}
