package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.http.HttpServletRequest
import java.util.UUID

/** 로그인하느라 멈춘 승인 화면을 기억한다. 주소를 요청에서 받지 않으므로 다른 사이트로 보내는 데 쓸 수 없다. */
internal object ReturnPath {
    private const val ATTRIBUTE = "access.return-path"

    fun approval(request: UUID): String = "/oauth/authorize?request=$request"

    fun remember(
        servletRequest: HttpServletRequest,
        path: String,
    ) = servletRequest.getSession(true).setAttribute(ATTRIBUTE, path)

    fun take(servletRequest: HttpServletRequest): String? {
        val session = servletRequest.getSession(false) ?: return null
        val path = session.getAttribute(ATTRIBUTE) as? String
        session.removeAttribute(ATTRIBUTE)
        return path
    }
}
