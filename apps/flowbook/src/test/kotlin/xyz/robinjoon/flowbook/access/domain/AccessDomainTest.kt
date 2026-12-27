package xyz.robinjoon.flowbook.access.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.access.AccessFixtures
import xyz.robinjoon.flowbook.access.AccessFixtures.now
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationDecision
import xyz.robinjoon.flowbook.access.domain.authorization.CodeExchange
import xyz.robinjoon.flowbook.access.domain.authorization.CodeRefusedException
import xyz.robinjoon.flowbook.access.domain.authorization.PkceChallenge
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.client.InvalidRedirectUriException
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import xyz.robinjoon.flowbook.access.domain.connection.ClientRef
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Duration
import java.util.UUID

class AccessDomainTest {
    @Test
    fun `고른 스페이스가 없으면 거절하고 원본을 바꿔도 준 범위는 그대로다`() {
        assertThatThrownBy { Grant.within(Permission.READ, emptySet()) }.isInstanceOf(InvalidAccessException::class.java)

        val chosen = mutableSetOf(AccessFixtures.space)
        val grant = Grant.within(Permission.READ, chosen)
        chosen += UUID.randomUUID()

        assertThat(grant.spaces).containsExactly(AccessFixtures.space)
        assertThat(Grant.everywhere(Permission.READ).spaces).isNull()
    }

    @Test
    fun `PKCE는 challenge를 만든 verifier만 받는다`() {
        val challenge = PkceChallenge(AccessFixtures.CHALLENGE)

        assertThat(challenge.matches(AccessFixtures.VERIFIER)).isTrue()
        assertThat(challenge.matches(AccessFixtures.CHALLENGE)).isFalse()
        assertThat(challenge.matches("")).isFalse()
        assertThatThrownBy { PkceChallenge("short") }.isInstanceOf(InvalidAccessException::class.java)
    }

    @ParameterizedTest
    @CsvSource(
        "http://localhost/callback, http://localhost:50111/callback, true",
        "http://127.0.0.1:1455/cb, http://127.0.0.1:1456/cb, true",
        "http://[::1]/cb, http://[::1]:9000/cb, true",
        "http://localhost/callback, http://127.0.0.1/callback, false",
        "http://localhost/callback, http://localhost/other, false",
        "http://localhost/callback, http://localhost/callback?next=1, false",
        "http://localhost/callback, http://localhost/callback#part, false",
        "http://localhost/callback, http://user@localhost/callback, false",
        "http://localhost/callback, https://localhost/callback, false",
        "https://app.example/cb, https://app.example/cb, true",
        "https://app.example/cb, https://app.example:8443/cb, false",
    )
    fun `돌아갈 주소는 같아야 하고 loopback만 포트가 달라도 된다`(
        registered: String,
        requested: String,
        allowed: Boolean,
    ) {
        val client = OAuthClient.register("client", ClientMetadata.of("도구", listOf(registered)), now)

        assertThat(client.allowsRedirect(requested)).isEqualTo(allowed)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "http://app.example/cb",
            "https://app.example/cb#part",
            "https://trusted.example@evil.example/cb",
            "myapp://callback",
            "javascript:alert(1)",
            "/callback",
            "https://bad host/cb",
            "https://app.example/\u202Ebc",
        ],
    )
    fun `믿을 수 없는 모양의 돌아갈 주소는 등록하지 않는다`(uri: String) {
        assertThatThrownBy { ClientMetadata.of("도구", listOf(uri)) }.isInstanceOf(InvalidAccessException::class.java)
    }

    @Test
    fun `돌아갈 주소는 10개, 하나에 2,000자까지 받는다`() {
        val longest = "https://app.example/".padEnd(2_000, 'a')

        assertThat(ClientMetadata.of("도구", List(10) { longest }).redirectUris).hasSize(10)
        for (uris in listOf(emptyList(), List(11) { longest }, listOf(longest + "a"))) {
            assertThatThrownBy { ClientMetadata.of("도구", uris) }.isInstanceOf(InvalidRedirectUriException::class.java)
        }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", " ", "\u200B", "\u3164", "\u2800", "Claude\u200BCode", "\u202EedoC edualC", "Claude\u2066Code", "Claude\nCode", "a\u0000b",
            "a\uFE0Fb", "a\uD800b", "a\u00A0b", "a\uDB40\uDD00b",
        ],
    )
    fun `다르게 읽히거나 보이지 않는 문자가 든 이름은 받지 않는다`(name: String) {
        assertThatThrownBy { ClientMetadata.of(name, listOf("https://app.example/cb")) }.isInstanceOf(InvalidAccessException::class.java)
    }

    @Test
    fun `보이는 글자로 된 이름은 그대로 받고 길면 글자를 쪼개지 않고 자른다`() {
        val redirects = listOf("https://app.example/cb")

        assertThat(ClientMetadata.of("  화면 흐름 도구 v2 (β) \uD83D\uDE80 ", redirects).name).isEqualTo("화면 흐름 도구 v2 (β) \uD83D\uDE80")
        assertThat(ClientMetadata.of("a".repeat(99) + "\uD83D\uDE80", redirects).name).isEqualTo("a".repeat(99))
    }

    @Test
    fun `확인한 클라이언트와 같은 이름으로 등록해도 표시가 다르다`() {
        val verified = ClientRef(AccessFixtures.CLAUDE_CODE, "Claude Code", "claude.ai")
        val imitation = ClientRef("client_1", "Claude Code (claude.ai)", null)

        assertThat(verified.label).isEqualTo("Claude Code (claude.ai)")
        assertThat(imitation.label).isEqualTo("Claude Code (claude.ai) (출처 미확인)")
    }

    @Test
    fun `메타데이터 문서로 확인한 클라이언트만 출처가 있다`() {
        assertThat(AccessFixtures.client.host).isEqualTo("claude.ai")
        assertThat(OAuthClient.register("client_1", AccessFixtures.client.metadata, now).host).isNull()
    }

    @Test
    fun `승인하지 않았거나 거절한 요청의 코드는 바꿀 수 없다`() {
        val request = AccessFixtures.request()
        val exchange =
            CodeExchange(AccessFixtures.CLAUDE_CODE, TokenHash.of("code"), AccessFixtures.CALLBACK, AccessFixtures.VERIFIER)

        assertThatThrownBy { request.exchange(exchange, now) }.isInstanceOf(CodeRefusedException::class.java)
        assertThatThrownBy { request.deny(now).exchange(exchange, now) }.isInstanceOf(CodeRefusedException::class.java)
        val (used, approval) = request.approve(AccessFixtures.approval("code"), now).exchange(exchange, now)
        assertThat(approval).isEqualTo(AccessFixtures.approval("code"))
        assertThat(used.decision).isEqualTo(AuthorizationDecision.Exchanged)
    }

    @Test
    fun `접근 토큰은 연결보다 오래가지 않는다`() {
        val connection = AccessFixtures.connection()
        val nearEnd = now.plus(Connection.lifetime).minus(Duration.ofMinutes(10))

        val rotated = connection.rotate(AccessFixtures.credentials("two", nearEnd), nearEnd)

        assertThat(rotated.credentials.accessExpiresAt).isEqualTo(connection.term.expiresAt)
        assertThat(rotated.term.expiresAt).isEqualTo(connection.term.expiresAt)
        assertThat(rotated.acceptsAccessAt(connection.term.expiresAt)).isFalse()
    }

    @Test
    fun `회수한 연결은 갱신할 수 없고 처음 회수한 시각을 지킨다`() {
        val revoked = AccessFixtures.connection().revoke(now)

        assertThat(revoked.acceptsAccessAt(now)).isFalse()
        assertThat(revoked.revoke(now.plusSeconds(60))).isEqualTo(revoked)
        assertThatThrownBy { revoked.rotate(AccessFixtures.credentials("two", now), now) }.isInstanceOf(InvalidAccessException::class.java)
    }

    @Test
    fun `로그인 기간은 하루에 한 번만 늘린다`() {
        val session = WebSession.start(TokenHash.of("session"), AccessFixtures.OWNER, now)

        assertThat(session.renewedAt(now.plus(Duration.ofHours(23)))).isNull()
        assertThat(session.renewedAt(now.plus(Duration.ofDays(1)))?.acceptsAt(now.plus(Duration.ofDays(30)))).isTrue()
        assertThat(session.acceptsAt(now.plus(Duration.ofDays(30)))).isFalse()
    }

    @Test
    fun `소유자 설정이 비면 시작하지 않고 로그인 이름은 대소문자를 가리지 않는다`() {
        assertThatIllegalArgumentException().isThrownBy { AccessSettings(" ", "https://flow.example.com") }

        val settings = AccessSettings(" RobinJoon ", "https://flow.example.com")
        assertThat(settings.isOwner("robinjoon")).isTrue()
        assertThat(settings.isOwner("robinjoon2")).isFalse()
        assertThat(settings.resource).isEqualTo("https://flow.example.com/mcp")
        assertThat(settings.accepts(listOf("https://flow.example.com/mcp/", "https://flow.example.com/mcp"))).isTrue()
        assertThat(settings.accepts(listOf("https://flow.example.com/mcp", "https://other.example/mcp"))).isFalse()
    }

    @ParameterizedTest
    @CsvSource(
        "https://flow.example.com, https://flow.example.com, true",
        "https://Flow.example.com:443/, https://flow.example.com, true",
        "https://flow.example.com:8443, https://flow.example.com:8443, true",
        "http://localhost:8080, http://localhost:8080, false",
        "http://localhost:80, http://localhost, false",
    )
    fun `공개 주소를 브라우저가 보내는 Origin과 같은 모양으로 맞춘다`(
        publicUrl: String,
        origin: String,
        https: Boolean,
    ) {
        val settings = AccessSettings(AccessFixtures.OWNER, publicUrl)

        assertThat(settings.issuer).isEqualTo(origin)
        assertThat(settings.https).isEqualTo(https)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "flow.example.com", "http://flow.example.com", "http://127.0.0.1:8080", "http://localhost.example.com", "https://",
            "https://flow.example.com/app", "https://flow.example.com?a=1", "https://flow.example.com#a", "https://user@flow.example.com",
            "ftp://flow.example.com", "https://flow example.com",
        ],
    )
    fun `경로 없는 https나 localhost가 아닌 공개 주소로는 시작하지 않는다`(publicUrl: String) {
        assertThatIllegalArgumentException().isThrownBy { AccessSettings(AccessFixtures.OWNER, publicUrl) }
    }
}
