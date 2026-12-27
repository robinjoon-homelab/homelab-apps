package xyz.robinjoon.flowbook.access.application.service

import xyz.robinjoon.flowbook.access.application.model.ClientRegistration
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import xyz.robinjoon.flowbook.access.application.port.output.OAuthClientRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import java.net.URI
import java.time.Clock

/**
 * Claude Code는 ID로 메타데이터 문서의 주소를 보내고 Codex는 먼저 등록해서 ID를 받는다. 둘 다 비밀번호가 없는 공개
 * 클라이언트라서 PKCE로만 확인한다.
 */
class ClientDirectory(
    private val clients: OAuthClientRepository,
    private val documents: ClientMetadataSource,
    private val secrets: SecretSource,
    private val clock: Clock,
) {
    fun find(clientId: String): OAuthClient? = clients.find(clientId)

    /** 문서는 바뀔 수 있어서 인가할 때마다 다시 받는다. 문서에 적힌 ID가 그 문서의 주소와 같아야 믿는다. */
    fun resolve(clientId: String): OAuthClient {
        if (!OAuthClient.isDocument(clientId)) return clients.find(clientId) ?: throw OAuthException("invalid_client", "unknown client_id")
        val host = hostOfDocument(clientId)
        // 첫 쿼리에서 데이터베이스 연결을 잡는다. 문서를 먼저 받아야 느린 서버를 기다리는 동안 연결을 붙잡지 않는다.
        val document = documents.fetch(clientId)
        if (document.clientId != clientId) throw OAuthException("invalid_client", "the metadata document names another client_id")
        requirePublic(document.tokenEndpointAuthMethod)
        val metadata = metadataOf(document.clientName ?: host, document.redirectUris)
        val client = clients.find(clientId)?.refreshed(metadata) ?: OAuthClient.register(clientId, metadata, clock.instant())
        clients.save(client)
        return client
    }

    fun register(registration: ClientRegistration): OAuthClient {
        requirePublic(registration.tokenEndpointAuthMethod)
        val unsupported = registration.grantTypes - setOf("authorization_code", "refresh_token")
        if (unsupported.isNotEmpty()) {
            throw OAuthException(
                "invalid_client_metadata",
                "unsupported grant_types: ${unsupported.joinToString()}",
            )
        }
        val metadata = metadataOf(registration.clientName ?: "MCP client", registration.redirectUris)
        val client = OAuthClient.register(REGISTERED_PREFIX + secrets.next(), metadata, clock.instant())
        clients.save(client)
        return client
    }

    private fun metadataOf(
        name: String,
        redirectUris: List<String>,
    ): ClientMetadata =
        try {
            ClientMetadata.of(name, redirectUris)
        } catch (exception: InvalidAccessException) {
            throw OAuthException("invalid_redirect_uri", exception.message.orEmpty(), exception)
        }

    private fun requirePublic(method: String?) {
        if (method != null && method != "none") {
            throw OAuthException("invalid_client_metadata", "only public clients are supported: token_endpoint_auth_method must be none")
        }
    }

    // draft-ietf-oauth-client-id-metadata-document의 조건이다. 길이 제한은 데이터베이스가 색인할 수 있는 크기를 지킨다.
    private fun hostOfDocument(clientId: String): String {
        val uri = clientId.takeIf { it.length <= MAX_ID_LENGTH }?.let { runCatching { URI(it) }.getOrNull() }
        val path = uri?.rawPath.orEmpty()
        val plain =
            uri?.rawUserInfo == null && uri?.rawFragment == null && path.length > 1 && path.split('/').none { it == "." || it == ".." }
        return uri?.host?.takeIf { plain }
            ?: throw OAuthException("invalid_client", "a client_id URL must be https with a path and no fragment or dot segments")
    }

    private companion object {
        const val REGISTERED_PREFIX = "client_"
        const val MAX_ID_LENGTH = 500
    }
}
