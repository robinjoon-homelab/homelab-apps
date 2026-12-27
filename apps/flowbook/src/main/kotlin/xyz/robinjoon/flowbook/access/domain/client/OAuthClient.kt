package xyz.robinjoon.flowbook.access.domain.client

import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.net.URI
import java.time.Instant

/** ID가 https 주소면 클라이언트가 공개한 메타데이터 문서의 주소이고, 아니면 이 서버가 등록하면서 만든 값이다. */
@AggregateRoot
@ConsistentCopyVisibility
data class OAuthClient private constructor(
    val clientId: String,
    val metadata: ClientMetadata,
    val registeredAt: Instant,
    val lastUsedAt: Instant,
) {
    /** 이름은 클라이언트가 스스로 적지만, 이 호스트는 서버가 문서를 직접 받아 확인했다. */
    val host: String? get() = if (isDocument(clientId)) URI(clientId).host else null

    fun allowsRedirect(uri: String): Boolean = metadata.redirectUris.any { RedirectUris.matches(it, uri) }

    /**
     * 소유자가 결정하기 전에도 브라우저를 보내도 되는 주소인지 알려 준다. 등록은 누구나 할 수 있어서, 등록한 https 주소로 바로
     * 보내면 이 서버의 주소로 시작하는 피싱 링크가 된다(RFC 9700 4.11.2).
     */
    fun trustsRedirect(uri: String): Boolean = host != null || RedirectUris.isLoopback(uri)

    fun refreshed(metadata: ClientMetadata): OAuthClient = copy(metadata = metadata)

    fun usedAt(at: Instant): OAuthClient = copy(lastUsedAt = at)

    companion object {
        fun isDocument(clientId: String): Boolean = clientId.startsWith("https://")

        fun register(
            clientId: String,
            metadata: ClientMetadata,
            at: Instant,
        ): OAuthClient = OAuthClient(clientId, metadata, at, at)

        fun restore(
            clientId: String,
            metadata: ClientMetadata,
            registeredAt: Instant,
            lastUsedAt: Instant,
        ): OAuthClient = OAuthClient(clientId, metadata, registeredAt, lastUsedAt)
    }
}
