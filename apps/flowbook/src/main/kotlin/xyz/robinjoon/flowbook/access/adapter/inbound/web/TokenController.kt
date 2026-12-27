package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.model.CodeGrant
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.model.RefreshGrant
import xyz.robinjoon.flowbook.access.application.port.input.TokenUseCase

@RestController
class TokenController(
    private val tokens: TokenUseCase,
) {
    @PostMapping("/oauth/token", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun token(
        @RequestParam params: Map<String, String>,
        @RequestParam(name = "resource", required = false) resources: List<String>?,
    ): ResponseEntity<Map<String, Any>> {
        val clientId = params["client_id"]
        val issued =
            when (params["grant_type"]) {
                "authorization_code" -> {
                    tokens.exchange(
                        CodeGrant(clientId, params["code"], params["code_verifier"], params["redirect_uri"], resources.orEmpty()),
                    )
                }

                "refresh_token" -> {
                    tokens.refresh(RefreshGrant(clientId, params["refresh_token"], resources.orEmpty()))
                }

                else -> {
                    throw OAuthException("unsupported_grant_type", "grant_type must be authorization_code or refresh_token")
                }
            }
        val body =
            mapOf(
                "access_token" to issued.accessToken,
                "token_type" to "Bearer",
                "expires_in" to issued.expiresIn,
                "refresh_token" to issued.refreshToken,
                "scope" to issued.scope,
            )
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body)
    }

    /** 공개 클라이언트에는 비밀번호가 없으므로 토큰을 가진 것만으로 회수할 수 있다(RFC 7009 2.1). */
    @PostMapping("/oauth/revoke", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun revoke(
        @RequestParam(required = false) token: String?,
    ) = tokens.revoke(token)
}
