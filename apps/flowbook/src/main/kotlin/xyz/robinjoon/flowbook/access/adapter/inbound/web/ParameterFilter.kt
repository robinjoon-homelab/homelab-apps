package xyz.robinjoon.flowbook.access.adapter.inbound.web

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.apache.tomcat.util.http.InvalidParameterException
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Tomcat은 해석하지 못한 매개변수를 값까지 오류 로그에 남긴다. 코드나 토큰이 남지 않도록 먼저 해석해 보고 값 없이 거절한다.
 *
 * 파일 올리기는 해석하는 것만으로 본문을 모두 받으므로 건드리지 않는다.
 */
class ParameterFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        val refusal = if (request.isMultipart()) null else refusalOf(request)
        if (refusal == null) chain.doFilter(request, response) else response.sendError(refusal)
    }

    private fun refusalOf(request: HttpServletRequest): Int? =
        try {
            request.parameterMap
            null
        } catch (exception: InvalidParameterException) {
            exception.errorCode
        }
}

internal fun HttpServletRequest.isMultipart(): Boolean = contentType?.startsWith("multipart/", ignoreCase = true) == true
