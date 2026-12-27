package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.CsrfTokenRepository
import org.springframework.security.web.csrf.DefaultCsrfToken
import xyz.robinjoon.flowbook.access.domain.TokenHash
import java.util.UUID

/**
 * 로그인 토큰에서 계산하므로 따로 저장하지 않는다. 쿠키끼리 비교하는 방식과 달리, 같은 상위 도메인의 다른 앱이 쿠키를
 * 심어도 맞는 값을 만들 수 없다.
 */
class SessionCsrfTokens(
    private val cookie: SessionCookie,
) : CsrfTokenRepository {
    override fun loadToken(request: HttpServletRequest): CsrfToken? = cookie.read(request)?.let { token(TokenHash.of("csrf:$it").value) }

    /** 로그인하지 않았으면 지킬 것도 없다. 맞힐 수 없는 값을 줘서 어떤 요청도 통과하지 못하게 한다. */
    override fun generateToken(request: HttpServletRequest): CsrfToken = token(UUID.randomUUID().toString())

    override fun saveToken(
        token: CsrfToken?,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) = Unit

    private fun token(value: String): CsrfToken = DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", value)
}
