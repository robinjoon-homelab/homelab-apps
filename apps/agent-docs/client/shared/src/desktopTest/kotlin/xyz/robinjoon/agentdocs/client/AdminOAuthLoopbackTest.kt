package xyz.robinjoon.agentdocs.client

import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assume.assumeTrue

class AdminOAuthLoopbackTest {
    private val redirect = "http://127.0.0.1:51411/callback"
    private val http = HttpClient.newHttpClient()

    @Test
    fun sameRegistrationReusesItsAccountAndANewRegistrationCanJoinExplicitly() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar))).use { server ->
            server.start()
            val store = Store(server.clientDirectory, vault = MemorySessionVault(), testOrigin = server.origin)
            try {
                runBlocking {
                    val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
                    store.completeLogin(login, server.callback(login, "fixture"))
                    verifyApprovals(store, server.origin)
                    val requestId = begin(server.origin, register(server.origin))
                    val stale = store.adminRequest(requestId)
                    store.logout()
                    val retry = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
                    store.completeLogin(retry, server.callback(retry, "fixture"))
                    assertFails { store.decideAdminRequest(stale, null) }
                    val current = store.adminRequest(requestId)
                    assertTrue("error=access_denied" in store.decideAdminRequest(current, null))
                    store.logout()
                }
            } finally {
                store.close()
            }
        }
    }

    private suspend fun verifyApprovals(store: ClientStore, origin: String) {
        val space = store.createSpace("테스트", "demo", "")
        val first = register(origin)
        val second = register(origin)
        val fresh = AdminGrant(mapOf(space.id to "comment"))
        val request = store.adminRequest(begin(origin, first))
        assertEquals("registered", request.client.kind)
        assertEquals("edit", request.requestedScope)
        exchange(origin, first, store.decideAdminRequest(request, fresh))
        val account = store.adminAccounts().single()
        assertEquals(fresh.spaces, account.spaces)
        val existing = store.adminRequest(begin(origin, first))
        val reuse = AdminGrant(accountId = account.id)
        assertFails { store.decideAdminRequest(existing, fresh) }
        assertFails { store.decideAdminRequest(existing, reuse.copy(global = true)) }
        exchange(origin, first, store.decideAdminRequest(existing, reuse))
        val joining = store.adminRequest(begin(origin, second))
        exchange(origin, second, store.decideAdminRequest(joining, reuse))
        val shared = store.adminAccounts().single()
        assertEquals(setOf(first, second), shared.clients.toSet())
        assertEquals(fresh.spaces, shared.spaces)
        val sessions = store.adminConnections()
        assertEquals(3, sessions.size)
        assertTrue(sessions.all { accountFor(listOf(shared), it)?.id == account.id })
        store.revokeAdminConnection(sessions.first().id)
        assertEquals(2, store.adminConnections().count { it.revokedAt == null })
        assertEquals(shared, store.adminAccounts().single())
        val denied = store.adminRequest(begin(origin, second))
        val target = store.decideAdminRequest(denied, null)
        assertTrue("error=access_denied" in target)
        assertFails { store.adminRequest(denied.id) }
        assertEquals(3, store.adminConnections().size)
    }

    private fun register(origin: String): String {
        val body = """{"client_name":"Sample","redirect_uris":["$redirect"],"token_endpoint_auth_method":"none"}"""
        val request = HttpRequest.newBuilder(URI("$origin/oauth/register"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(201, response.statusCode())
        return Json.parseToJsonElement(response.body()).jsonObject.required("client_id")
    }

    private fun begin(origin: String, clientId: String): String {
        val query = "client_id=$clientId&redirect_uri=${encode(redirect)}&response_type=code&scope=edit" +
            "&code_challenge_method=S256&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&state=fixture"
        val request = HttpRequest.newBuilder(URI("$origin/oauth/authorize?$query")).build()
        val response = http.send(request, HttpResponse.BodyHandlers.discarding())
        assertEquals(302, response.statusCode())
        val location = response.headers().firstValue("Location").orElseThrow()
        check(location.contains("/oauth/authorize?request="))
        return location.substringAfter("request=")
    }

    private fun exchange(origin: String, clientId: String, callback: String) {
        check(callback.startsWith("$redirect?") && "code=" in callback)
        val code = callback.substringAfter("code=").substringBefore('&')
        val body = "client_id=$clientId&grant_type=authorization_code&redirect_uri=${encode(redirect)}" +
            "&code=$code&code_verifier=dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val request = HttpRequest.newBuilder(URI("$origin/oauth/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build()
        assertEquals(200, http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode())
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)
}
