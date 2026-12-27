package xyz.robinjoon.flowbook.access.application.service

import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.domain.TokenHash

/** 앞에 붙인 이름 덕분에 새어 나온 값이 무엇인지 바로 알 수 있다. */
internal object Tokens {
    const val ACCESS = "access_"
    const val REFRESH = "refresh_"
    const val CODE = "code_"
    const val SESSION = "session_"

    fun next(
        secrets: SecretSource,
        prefix: String,
    ): Pair<String, TokenHash> {
        val raw = prefix + secrets.next()
        return raw to TokenHash.of(raw)
    }
}
