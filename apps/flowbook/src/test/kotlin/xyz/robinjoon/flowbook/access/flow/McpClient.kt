package xyz.robinjoon.flowbook.access.flow

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.URLDecoder
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.util.Base64

/** 연결을 신청하는 에이전트. 사람의 브라우저와 쿠키를 나누지 않는다. */
class McpClient(
    port: Int,
    private val clientId: String,
    private val redirectUri: String,
) {
    private val http = Browser(port, origin = null)
    private val verifier = "verifier-".padEnd(64, 'v')
    private val challenge =
        Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    /** 에이전트가 사람의 브라우저에서 열어 주는 주소다. */
    fun authorizeUrl(vararg changes: Pair<String, String>): String {
        val parameters =
            mapOf(
                "response_type" to "code",
                "client_id" to clientId,
                "redirect_uri" to redirectUri,
                "state" to "a b&c",
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
                "scope" to "read comment",
                "resource" to "http://localhost:8080/mcp",
            ) + changes
        return "/oauth/authorize?" + encoded(*parameters.toList().toTypedArray())
    }

    fun exchange(
        code: String,
        vararg changes: Pair<String, String>,
    ): HttpResponse<String> {
        val parameters =
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to clientId,
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to redirectUri,
                "resource" to "http://localhost:8080/mcp",
            ) + changes
        return http.submit("/oauth/token", *parameters.toList().toTypedArray())
    }

    fun refresh(token: String): HttpResponse<String> =
        http.submit("/oauth/token", "grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to token)

    fun revoke(token: String): HttpResponse<String> = http.submit("/oauth/revoke", "client_id" to clientId, "token" to token)

    fun callMcp(token: String): HttpResponse<String> = http.get("/mcp/caller", "Authorization" to "Bearer $token")
}

fun HttpResponse<String>.json(): JsonNode = JsonMapper.shared().readTree(body())

fun HttpResponse<String>.text(field: String): String = json().path(field).stringValue()

fun parameter(
    location: String,
    name: String,
): String? =
    location
        .substringAfter('?')
        .split('&')
        .firstOrNull { it.startsWith("$name=") }
        ?.let { URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }
