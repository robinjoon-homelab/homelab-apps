package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import homelab.testing.postgres.MigratedPostgresDatabase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.access.AccessFixtures
import xyz.robinjoon.flowbook.access.AccessFixtures.now
import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.Permission
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.authorization.Approval
import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationDecision
import xyz.robinjoon.flowbook.access.domain.authorization.CodeExchange
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Duration

class AccessRepositoriesTest {
    private val database = MigratedPostgresDatabase()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `로그인은 토큰 해시로 찾고 오래 쓰지 않은 것만 지운다`() {
        val sessions = ExposedWebSessionRepository()
        val old = WebSession.start(TokenHash.of("old"), AccessFixtures.OWNER, now)
        val recent = WebSession.start(TokenHash.of("recent"), AccessFixtures.OWNER, now)
        val renewed = requireNotNull(recent.renewedAt(now.plus(Duration.ofDays(2))))

        database.inTransaction {
            sessions.add(old)
            sessions.add(recent)
            sessions.update(renewed)
            sessions.deleteUnusedSince(now.plus(Duration.ofDays(1)))
        }

        assertThat(database.inTransaction { sessions.find(old.tokenHash) }).isNull()
        assertThat(database.inTransaction { sessions.find(recent.tokenHash) }).isEqualTo(renewed)
        database.inTransaction { sessions.delete(recent.tokenHash) }
        assertThat(database.inTransaction { sessions.find(recent.tokenHash) }).isNull()
    }

    @Test
    fun `같은 클라이언트를 다시 저장하면 이름과 주소를 바꾼다`() {
        val clients = ExposedOAuthClientRepository()
        val changed = AccessFixtures.client.refreshed(ClientMetadata.of("새 이름", listOf("https://a.example/1", "https://a.example/2")))

        database.inTransaction {
            clients.save(AccessFixtures.client)
            clients.save(changed)
        }

        assertThat(database.inTransaction { clients.find(AccessFixtures.CLAUDE_CODE) }).isEqualTo(changed)
        assertThat(database.inTransaction { clients.find("client_unknown") }).isNull()
    }

    @Test
    fun `승인한 내용을 그대로 읽고 이미 쓴 코드도 찾는다`() {
        val requests = ExposedAuthorizationRequestRepository()
        val pending = AccessFixtures.request()
        val approved = pending.approve(Approval(AccessFixtures.OWNER, Grant.everywhere(Permission.EDIT), TokenHash.of("code")), now)
        val exchange =
            CodeExchange(AccessFixtures.CLAUDE_CODE, TokenHash.of("code"), AccessFixtures.CALLBACK, AccessFixtures.VERIFIER)
        database.inTransaction {
            ExposedOAuthClientRepository().save(AccessFixtures.client)
            requests.add(pending)
        }

        assertThat(database.inTransaction { requests.find(pending.id) }).isEqualTo(pending)
        database.inTransaction { requests.update(approved) }
        assertThat(database.inTransaction { requests.findForUpdate(pending.id) }).isEqualTo(approved)
        database.inTransaction { requests.update(approved.exchange(exchange, now).first) }
        assertThat(database.inTransaction { requests.findByCodeForUpdate(TokenHash.of("code")) }?.decision)
            .isEqualTo(AuthorizationDecision.Exchanged)
    }

    @Test
    fun `거절한 요청에는 승인 내용이 없다`() {
        val requests = ExposedAuthorizationRequestRepository()
        val denied = AccessFixtures.request(requested = null).deny(now)

        database.inTransaction {
            ExposedOAuthClientRepository().save(AccessFixtures.client)
            requests.add(AccessFixtures.request(requested = null))
            requests.update(denied)
        }

        assertThat(database.inTransaction { requests.find(denied.id) }).isEqualTo(denied)
    }

    @Test
    fun `연결은 두 토큰으로 찾고 갱신하면 이전 토큰으로 찾을 수 없다`() {
        val connections = ExposedConnectionRepository()
        val connection = AccessFixtures.connection()
        val later = now.plusSeconds(60)
        val rotated = connection.rotate(AccessFixtures.credentials("two", later), later)
        val newer = AccessFixtures.connection("newer", later)
        database.inTransaction {
            connections.add(connection)
            connections.add(newer)
        }

        assertThat(database.inTransaction { connections.findByAccess(TokenHash.of("access-one")) }).isEqualTo(connection)
        assertThat(database.inTransaction { connections.findByRefreshForUpdate(TokenHash.of("refresh-one")) }).isEqualTo(connection)
        database.inTransaction { connections.update(rotated) }
        assertThat(database.inTransaction { connections.findByTokenForUpdate(TokenHash.of("access-one")) }).isNull()
        assertThat(database.inTransaction { connections.findByTokenForUpdate(TokenHash.of("refresh-one")) }).isNull()
        assertThat(database.inTransaction { connections.findByTokenForUpdate(TokenHash.of("access-two")) }).isEqualTo(rotated)
        assertThat(database.inTransaction { connections.list() }).containsExactly(newer, rotated)
    }

    @Test
    fun `사용 시각을 남겨도 회수한 상태는 바뀌지 않는다`() {
        val connections = ExposedConnectionRepository()
        val connection = AccessFixtures.connection()
        val usedAt = now.plusSeconds(90)

        database.inTransaction {
            connections.add(connection)
            connections.update(connection.revoke(now.plusSeconds(60)))
            connections.recordUse(connection.id, usedAt)
        }

        val stored = database.inTransaction { connections.findForUpdate(connection.id) }
        assertThat(stored?.term?.lastUsedAt).isEqualTo(usedAt)
        assertThat(stored?.isActiveAt(usedAt)).isFalse()
    }
}
