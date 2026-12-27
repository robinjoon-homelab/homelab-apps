package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.model.AccessSettings

@RestController
class OAuthMetadataController(
    private val settings: AccessSettings,
) {
    /** 클라이언트마다 찾는 주소가 달라서 두 곳에서 같은 문서를 준다(RFC 9728 3.1). */
    @GetMapping("/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp")
    fun protectedResource(): Map<String, Any> =
        mapOf(
            "resource" to settings.resource,
            "authorization_servers" to listOf(settings.issuer),
            "scopes_supported" to OAuthScopes.all,
            "bearer_methods_supported" to listOf("header"),
            "resource_name" to "화면 흐름",
        )

    @GetMapping("/.well-known/oauth-authorization-server")
    fun authorizationServer(): Map<String, Any> =
        mapOf(
            "issuer" to settings.issuer,
            "authorization_endpoint" to "${settings.issuer}/oauth/authorize",
            "token_endpoint" to "${settings.issuer}/oauth/token",
            "registration_endpoint" to "${settings.issuer}/oauth/register",
            "revocation_endpoint" to "${settings.issuer}/oauth/revoke",
            "response_types_supported" to listOf("code"),
            "grant_types_supported" to listOf("authorization_code", "refresh_token"),
            "code_challenge_methods_supported" to listOf("S256"),
            "token_endpoint_auth_methods_supported" to listOf("none"),
            "revocation_endpoint_auth_methods_supported" to listOf("none"),
            "scopes_supported" to OAuthScopes.all,
            "client_id_metadata_document_supported" to true,
            "authorization_response_iss_parameter_supported" to true,
        )
}
