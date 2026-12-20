package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdminLoopbackTest {
    @Test
    fun ownerAndMemberUseTheSpringAdminEndpoints() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar))).use { server ->
            server.start()
            runBlocking {
                val owner = session(server, "fixture")
                try {
                    assertTrue(owner.owner)
                    val space = settings(owner)
                    membership(server, owner, space)
                    connections(owner, space)
                    webhooks(owner, server.origin)
                    owner.logout()
                } finally {
                    owner.close()
                }
            }
        }
    }

    private suspend fun session(server: LoopbackServer, account: String): ClientStore {
        val store = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
        try {
            val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
            store.completeLogin(login, server.callback(login, account))
            assertEquals(account, store.login)
            return store
        } catch (failure: Throwable) {
            store.close()
            throw failure
        }
    }

    private suspend fun settings(owner: ClientStore): AdminSpace {
        val created = owner.createSpace("검증용", "original", "")
        val before = owner.adminSpace(created.slug)
        assertEquals(before.id, owner.adminSpaces().single().id)
        val links = listOf(
            AdminLink("github_repository", "sample/first"),
            AdminLink("github_repository", "sample/second"),
            AdminLink("github_organization", "sample"),
            AdminLink("local_path", "/tmp/example/"),
            AdminLink("url", "https://example.invalid/docs"),
        )
        val patch = before.copy(name = "관리 검증", slug = "updated", description = "실제 계약", links = links)
        val saved = owner.saveAdminSpace(before, patch)
        assertEquals(before.id, saved.id)
        assertEquals("updated", owner.adminSpace(created.slug).slug)
        val current = owner.adminSpace(saved.slug)
        assertEquals("관리 검증", current.name)
        assertEquals("실제 계약", current.description)
        assertEquals(links.map { it.normalized() }.toSet(), current.links.toSet())
        assertEquals("sample/second", owner.setAdminRepository(saved.slug, "sample/second").defaultRepository)
        assertNull(owner.setAdminRepository(saved.slug, null).defaultRepository)
        val doc = owner.create(saved.slug, "지침", "검증 문서")
        assertEquals(doc.id, owner.setAdminGuide(saved.slug, doc.id).agentGuide?.documentId)
        owner.trash(doc.id)
        assertEquals("trashed", owner.adminSpace(saved.slug).agentGuideIssue)
        assertEquals(doc.id, owner.adminTrash(saved.slug).single().id)
        owner.untrash(doc.id)
        assertTrue(owner.adminTrash(saved.slug).isEmpty())
        assertNull(owner.setAdminGuide(saved.slug, null).agentGuide)
        assertNotNull(owner.archiveAdminSpace(saved.slug, true).archivedAt)
        assertNull(owner.archiveAdminSpace(saved.slug, false).archivedAt)
        return owner.adminSpace(saved.slug)
    }

    private suspend fun membership(server: LoopbackServer, owner: ClientStore, space: AdminSpace) {
        assertTrue(owner.adminMembers(space.id).isEmpty())
        assertFailsWith<IllegalStateException> { owner.inviteAdminMember(space.id, "fixture", "editor") }
        val invite = owner.inviteAdminMember(space.id, "uninvited", "editor")
        assertEquals("pending", invite.state)
        val duplicate = assertFailsWith<ClientConflict> {
            owner.inviteAdminMember(space.id, "Uninvited", "commenter")
        }
        assertEquals(invite.id, duplicate.membershipId)
        val member = session(server, "uninvited")
        try {
            assertFalse(member.owner)
            assertEquals("active", owner.adminMembers(space.id).single().state)
            assertTrue(member.home().single().canEdit)
            assertEquals("commenter", owner.changeAdminMember(invite.id, "commenter").role)
            assertFalse(member.home().single().canEdit)
            verifyIsolation(server, owner, member, space, invite.id)
            assertFailsWith<IllegalStateException> { member.adminWebhooks() }
            // UI와 클라이언트 권한 검사를 통과하지 않아도 서버가 독립적으로 거부해야 한다.
            for (path in listOf("/api/memberships?space=${space.id}", "/api/webhooks")) {
                val denied = assertFailsWith<IllegalStateException> { member.withRemote { requestJson(path) } }
                assertEquals("접근 권한이 없습니다.", denied.message)
            }
            owner.revokeAdminMember(invite.id)
            assertTrue(owner.adminMembers(space.id).isEmpty())
        } finally {
            member.close()
        }
    }

    private suspend fun verifyIsolation(
        server: LoopbackServer, owner: ClientStore, member: ClientStore, space: AdminSpace, invitation: String,
    ) {
        assertTrue(owner.adminConnections().isEmpty())
        val grant = AdminGrant(mapOf(space.id to "comment"), days = "1")
        val owned = owner.issueAdminToken("동일한 이름", grant)
        val ownerAccount = owner.adminAccounts().single()
        assertTrue(member.adminConnections().isEmpty())
        assertTrue(member.adminAccounts().isEmpty())
        val issued = member.issueAdminToken("동일한 이름", grant)
        val account = member.adminAccounts().single()
        assertEquals(listOf("script:${issued.item.id}"), account.clients)
        assertEquals(listOf(issued.item), member.adminConnections())
        assertEquals(listOf(owned.item), owner.adminConnections())
        assertEquals(listOf(ownerAccount), owner.adminAccounts())
        assertFails { member.revokeAdminConnection(owned.item.id) }
        assertFails { owner.revokeAdminConnection(issued.item.id) }
        assertFails { member.updateAdminAccount(ownerAccount.id, AdminGrant()) }
        assertFails { owner.updateAdminAccount(account.id, AdminGrant()) }
        assertFails { member.issueAdminToken("초과", grant.copy(spaces = mapOf(space.id to "edit"))) }
        assertFails { member.updateAdminAccount(account.id, grant.copy(global = true)) }
        for (excess in listOf(grant.copy(global = true), AdminGrant(mapOf(space.id to "edit")))) {
            val denied = assertFailsWith<IllegalStateException> {
                member.withRemote {
                    requestJson("/api/connections/accounts/${account.id}", HttpMethod.Patch, excess.permissions(owner = true))
                }
            }
            assertEquals("입력한 경로와 내용을 확인하세요.", denied.message)
        }
        assertEquals(account, member.adminAccounts().single())
        assertEquals(listOf(ownerAccount), owner.adminAccounts())
        assertNull(owner.adminConnections().single().revokedAt)
        assertNull(member.adminConnections().single().revokedAt)
        checkAgentDenied(server.origin, issued.secret)
        owner.changeAdminMember(invitation, "editor")
        member.updateAdminAccount(account.id, AdminGrant(mapOf(space.id to "edit")))
        assertEquals(mapOf(space.id to "edit"), member.adminAccounts().single().spaces)
        owner.changeAdminMember(invitation, "commenter")
        assertEquals(mapOf(space.id to "comment"), member.adminAccounts().single().spaces)
        member.updateAdminAccount(account.id, AdminGrant())
        assertTrue(member.adminAccounts().single().spaces.isEmpty())
        assertNull(member.adminConnections().single().revokedAt)
        member.revokeAdminConnection(issued.item.id)
        assertNotNull(member.adminConnections().single().revokedAt)
        assertEquals(account.id, member.adminAccounts().single().id)
        owner.revokeAdminConnection(owned.item.id)
    }

    private fun checkAgentDenied(origin: String, ephemeral: String) {
        val http = HttpClient.newHttpClient()
        for (path in listOf("/api/connections", "/api/connections/accounts")) {
            val request = HttpRequest.newBuilder(URI(origin + path)).header("Authorization", "Bearer $ephemeral").build()
            assertEquals(403, http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode())
        }
    }

    private suspend fun connections(owner: ClientStore, space: AdminSpace) {
        val grant = AdminGrant(mapOf(space.id to "read"), days = "1")
        val issued = owner.issueAdminToken("임시 스크립트", grant)
        assertTrue(issued.secret.isNotBlank())
        val id = owner.adminConnections().single { it.revokedAt == null }.id
        assertEquals(issued.item.id, id)
        assertEquals("script", issued.item.kind)
        val account = assertNotNull(accountFor(owner.adminAccounts(), issued.item))
        val changed = grant.copy(spaces = mapOf(space.id to "comment"), global = true)
        owner.updateAdminAccount(account.id, changed)
        val updated = assertNotNull(accountFor(owner.adminAccounts(), issued.item))
        assertEquals("comment", updated.spaces[space.id])
        assertTrue(updated.manageGlobalLibrary)
        owner.revokeAdminConnection(id)
        assertNotNull(owner.adminConnections().single { it.id == id }.revokedAt)
        assertEquals(updated, accountFor(owner.adminAccounts(), issued.item))
        owner.updateAdminAccount(account.id, AdminGrant())
        val cleared = assertNotNull(accountFor(owner.adminAccounts(), issued.item))
        assertTrue(cleared.spaces.isEmpty())
        assertFalse(cleared.manageGlobalLibrary)
        assertFailsWith<IllegalStateException> { owner.adminRequest(UUID.randomUUID().toString()) }
    }

    private suspend fun webhooks(owner: ClientStore, origin: String) {
        // 모든 문서 변경이 끝난 뒤 임시 서버 자신의 루프백 주소만 등록한다.
        assertTrue(owner.adminWebhooks().isEmpty())
        val issued = owner.registerAdminWebhook("$origin/fixture", setOf("comment.mentioned"))
        val endpoint = owner.adminWebhooks().single()
        assertEquals(issued.item.id, endpoint.id)
        assertTrue(endpoint.active)
        val rotated = owner.rotateAdminWebhook(endpoint.id)
        assertTrue(rotated.secret.isNotEmpty() && rotated.secret != issued.secret)
        assertNotNull(rotated.item.secretRotatedAt)
        assertFalse(owner.stopAdminWebhook(endpoint.id).active)
        assertEquals("owner", owner.adminWebhooks().single().stopReason)
        assertTrue(owner.adminDeliveries(endpoint.id).isEmpty())
    }
}
