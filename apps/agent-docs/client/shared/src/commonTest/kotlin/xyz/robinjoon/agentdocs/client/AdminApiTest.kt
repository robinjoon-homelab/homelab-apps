package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class AdminApiTest {
    private val connection = """{"id":"c","kind":"script","name":"CI","clientId":null,"createdAt":"2026-01-01T00:00:00Z","expiresAt":"2099-01-01T00:00:00Z"}"""
    private val hook = """{"id":"h","url":"https://test.example","events":["comment.created"],"active":true,"createdAt":"2026-01-01T00:00:00Z"}"""
    private val member = """{"id":"m","login":"tester","avatarUrl":"https://github.com/tester.png","role":"editor","state":"pending"}"""
    private val space = """{"id":"s","slug":"sample","name":"Sample"}"""

    private suspend fun fixture(
        owner: Boolean = true,
        answer: (String, JsonObject) -> String,
        test: suspend ClientStore.() -> Unit,
    ) {
        val engine = MockEngine { request ->
            assertEquals("docs.example", request.url.host)
            if (request.url.encodedPath == "/api/me") {
                respond("""{"login":"tester","owner":$owner}""", headers = headersOf("Set-Cookie", "XSRF-TOKEN=check"))
            } else {
                if (request.method != HttpMethod.Get) assertEquals("check", request.headers["X-XSRF-TOKEN"])
                val body = request.body.toByteArray().decodeToString().ifBlank { "{}" }
                val reply = answer("${request.method.value} ${request.url.fullPath}", Json.parseToJsonElement(body).jsonObject)
                when {
                    reply.startsWith("409 ") -> respond(reply.drop(4), HttpStatusCode.Conflict)
                    reply.startsWith("403 ") -> respond(reply.drop(4), HttpStatusCode.Forbidden)
                    reply.isEmpty() -> respond("", HttpStatusCode.NoContent)
                    else -> respond(reply)
                }
            }
        }
        val vault = MemorySessionVault(SavedSession("https://docs.example", "fake").encode())
        val store = Store("unused", HttpClient(engine) { followRedirects = false }, vault)
        try {
            store.restoreSession()
            store.test()
        } finally {
            store.close()
        }
    }

    @Test
    fun nonOwnerCannotSendAdminRequests() = runTest {
        fixture(false, { _, _ -> fail("소유자가 아닌 계정으로 관리 요청 전송") }) {
            assertFails { adminSpaces() }
            assertFails { adminWebhooks() }
            assertFails { adminSpace("sample") }
            assertFails { adminMembers("s") }
            assertFails { inviteAdminMember("s", "tester", "editor") }
        }
    }

    @Test
    fun spacePatchIncludesOnlyChangesAndExplicitClears() = runTest {
        fixture(answer = { path, json ->
            when (path) {
                "GET /api/spaces" -> "[$space]"
                "GET /api/spaces/sample" -> space
                "GET /api/spaces/sample/trash" -> "[]"
                "PATCH /api/spaces/sample" -> {
                    when {
                        "links" in json -> {
                            assertEquals(setOf("links", "name"), json.keys)
                            assertEquals("/tmp/demo", json["links"]!!.jsonArray.single().jsonObject.value("value"))
                            assertEquals("New", json.value("name"))
                        }
                        "agentGuideDocumentId" in json -> assertEquals(JsonNull, json["agentGuideDocumentId"])
                        "defaultRepository" in json -> assertEquals(JsonNull, json["defaultRepository"])
                        else -> assertEquals(true, json["archived"]?.jsonPrimitive?.boolean)
                    }
                    space
                }
                else -> fail(path)
            }
        }) {
            val current = adminSpace("sample")
            assertEquals(current, adminSpaces().single())
            assertEquals(current, saveAdminSpace(current, current.copy(name = " New ", links = listOf(AdminLink("local_path", " /tmp/demo// ")))))
            assertEquals(current, setAdminGuide("sample", null))
            assertEquals(current, setAdminRepository("sample", null))
            assertEquals(current, archiveAdminSpace("sample", true))
            assertTrue(adminTrash("sample").isEmpty())
            assertFails { saveAdminSpace(current, current.copy(slug = "-bad")) }
            assertFails { saveAdminSpace(current, current.copy(links = listOf(AdminLink("url", "file:///tmp")))) }
        }
    }

    @Test
    fun invitesIdentifyExistingMemberAndAllowRoleChangeOrRevoke() = runTest {
        fixture(answer = { path, json ->
            when (path) {
                "GET /api/memberships?space=s" -> "[$member]"
                "POST /api/memberships" -> {
                    assertEquals("s", json.value("space"))
                    assertEquals("editor", json.value("role"))
                    if (json.value("login") == "tester") member else """409 {"code":"conflict","membershipId":"m"}"""
                }
                "PATCH /api/memberships/m" -> {
                    assertEquals("commenter", json.value("role"))
                    member.replace("editor", "commenter")
                }
                "DELETE /api/memberships/m" -> ""
                else -> fail(path)
            }
        }) {
            assertEquals("pending", inviteAdminMember("s", " tester ", "editor").state)
            assertEquals("m", assertFailsWith<ClientConflict> { inviteAdminMember("s", "duplicate", "editor") }.membershipId)
            assertEquals("editor", adminMembers("s").single().role)
            assertEquals("commenter", changeAdminMember("m", "commenter").role)
            revokeAdminMember("m")
            assertFails { inviteAdminMember("s", "bad--name", "editor") }
            assertFails { inviteAdminMember("s", "tester", "owner") }
        }
    }

    @Test
    fun scriptGrantAndRegrantDoNotPersistSecretOrExtendExpiry() = runTest {
        fixture(answer = { path, json ->
            when (path) {
                "GET /api/connections" -> "[$connection]"
                "POST /api/connections" -> {
                    assertEquals("CI", json.value("name"))
                    assertEquals(90, json.getValue("expiresInDays").jsonPrimitive.int)
                    assertEquals(setOf("name", "permissions", "expiresInDays"), json.keys)
                    val permissions = json.getValue("permissions").jsonObject
                    assertEquals(false, permissions.getValue("manageGlobalLibrary").jsonPrimitive.boolean)
                    assertEquals("read", permissions.getValue("spaces").jsonObject.value("s"))
                    """{"connection":$connection,"token":"mock-value"}"""
                }
                "PATCH /api/connections/accounts/a" -> {
                    assertEquals(setOf("spaces", "manageGlobalLibrary"), json.keys)
                    assertEquals("edit", json.getValue("spaces").jsonObject.value("s"))
                    assertEquals("true", json.value("manageGlobalLibrary"))
                    ""
                }
                "GET /api/connections/accounts" -> """[{"id":"a","clients":["script:c"],"name":"CI","spaces":{"s":"edit"},"manageGlobalLibrary":true}]"""
                "DELETE /api/connections/c" -> ""
                else -> fail(path)
            }
        }) {
            val grant = AdminGrant(mapOf("s" to "read"))
            val issued = issueAdminToken(" CI ", grant)
            assertTrue(issued.secret == "mock-value")
            assertFalse(issued.toString().contains(issued.secret))
            assertEquals(issued.item, adminConnections().single())
            updateAdminAccount("a", grant.copy(spaces = mapOf("s" to "edit"), global = true))
            val account = assertNotNull(accountFor(adminAccounts(), issued.item))
            assertEquals("edit", account.spaces["s"])
            assertTrue(account.manageGlobalLibrary)
            revokeAdminConnection("c")
            assertFails { issueAdminToken("CI", grant.copy(days = "366")) }
            assertFails { issueAdminToken("CI", grant.copy(days = "0")) }
            assertFails { issueAdminToken("CI", AdminGrant()) }
            assertFails { issueAdminToken("", grant) }
        }
    }

    @Test
    fun approvalReturnsOnlyToTheVerifiedClient() = runTest {
        val redirect = "http://127.0.0.1:4321/callback"
        fixture(answer = { path, json ->
            when (path) {
                "GET /api/connections/accounts" -> "[]"
                "GET /api/oauth/requests/r" -> """{"id":"r","client":{"id":"client","kind":"registered"},"redirectHost":"127.0.0.1","expiresAt":"2099-01-01T00:00:00Z"}"""
                "POST /api/oauth/requests/r/approve" -> {
                    assertEquals(setOf("permissions", "expiresInDays"), json.keys)
                    assertEquals("comment", json.getValue("permissions").jsonObject.getValue("spaces").jsonObject.value("s"))
                    assertEquals("365", json.value("expiresInDays"))
                    """{"redirectTo":"$redirect?code=fake"}"""
                }
                "POST /api/oauth/requests/r/deny" -> {
                    assertTrue(json.isEmpty())
                    """{"redirectTo":"$redirect?error=access_denied"}"""
                }
                else -> fail(path)
            }
        }) {
            val request = adminRequest("r")
            assertFalse(request.warn)
            assertEquals("client", request.label)
            assertEquals("$redirect?code=fake", decideAdminRequest(request, AdminGrant(mapOf("s" to "comment"), days = "365")))
            assertEquals("$redirect?error=access_denied", decideAdminRequest(request, null))
            assertFails { decideAdminRequest(request.copy(expiresAt = "2000-01-01T00:00:00Z"), null) }
            assertFails { decideAdminRequest(request.copy(redirectHost = "malicious.example"), null) }
            assertFails { adminRequest("../outside") }
            assertFalse(validAdminRedirect("http://docs.example", "docs.example"))
            assertFalse(validAdminRedirect("https://other.example@docs.example/", "docs.example"))
            assertTrue(validAdminRedirect("https://docs.example/", "docs.example"))
        }
    }

    @Test
    fun webhookRegistrationRotationStopAndDeliveries() = runTest {
        fixture(answer = { path, json ->
            when (path) {
                "GET /api/webhooks" -> "[$hook]"
                "POST /api/webhooks" -> {
                    assertEquals("https://test.example", json.value("url"))
                    assertEquals("""["comment.created"]""", json["events"].toString())
                    """{"endpoint":$hook,"secret":"initial"}"""
                }
                "POST /api/webhooks/h/secret" -> """{"endpoint":$hook,"secret":"rotated"}"""
                "POST /api/webhooks/h/stop" -> hook.replace("true", "false")
                "GET /api/webhooks/h/deliveries?limit=50" ->
                    """[{"webhookId":"w","event":"comment.created","occurredAt":"2026-01-01T00:00:00Z","state":"pending","attempts":1,"maxAttempts":8,"lastError":"timeout"}]"""
                "POST /api/webhooks/missing/secret" -> "403 private-response"
                else -> fail(path)
            }
        }) {
            val events = setOf("comment.created")
            val issued = registerAdminWebhook(" https://test.example ", events)
            assertEquals("initial", issued.secret)
            assertEquals(issued.item, adminWebhooks().single())
            assertEquals("rotated", rotateAdminWebhook("h").secret)
            assertFalse(stopAdminWebhook("h").active)
            val delivery = adminDeliveries("h").single()
            assertEquals("재시도 대기 · 마지막 15초 안에 응답 없음 · 1/8회", delivery.status(true))
            assertEquals("엔드포인트가 중지되어 보내지 않음", delivery.status(false))
            assertEquals("실패 · 수신처가 410으로 거부 · 1/8회", delivery.copy(state = "failed", lastStatus = 410).status(false))
            assertFails { registerAdminWebhook("https://user:pass@test.example", events) }
            assertFails { registerAdminWebhook("https://test.example#frag", events) }
            assertFails { registerAdminWebhook("https://test.example", emptySet()) }
            assertFalse(assertFails { rotateAdminWebhook("missing") }.message.orEmpty().contains("private-response"))
        }
    }

    @Test
    fun memberCanDelegateWithinEachSpaceAndClearAll() = runTest {
        fixture(false, { path, json ->
            when (path) {
                "GET /api/spaces" -> """[{"id":"s","permission":"comment"},{"id":"r","permission":"read"}]"""
                "GET /api/connections" -> "[$connection]"
                "POST /api/connections" -> {
                    assertEquals("""{"s":"comment","r":"read"}""", json.getValue("permissions").jsonObject["spaces"].toString())
                    """{"connection":$connection,"token":"fixture"}"""
                }
                "PATCH /api/connections/accounts/a" -> {
                    assertEquals("""{"spaces":{},"manageGlobalLibrary":false}""", json.toString())
                    ""
                }
                else -> fail(path)
            }
        }) {
            val grant = AdminGrant(mapOf("s" to "comment", "r" to "read"))
            assertEquals(adminConnections().single(), issueAdminToken("CI", grant).item)
            updateAdminAccount("a", AdminGrant())
            for (invalid in listOf("s" to "edit", "r" to "comment", "missing" to "read", "s" to "owner")) {
                assertFailsWith<IllegalArgumentException> { issueAdminToken("CI", AdminGrant(mapOf(invalid))) }
            }
            assertFailsWith<IllegalArgumentException> { updateAdminAccount("a", grant.copy(global = true)) }
            assertFailsWith<IllegalArgumentException> { issueAdminToken("CI", grant.copy(global = true)) }
        }
    }

    @Test
    fun accountSelectionIsBoundToRegistrationNotName() = runTest {
        val accounts = """[
          {"id":"script","clients":["script:c"],"name":"Same","spaces":{}},
          {"id":"known","clients":["adc_old"],"name":"Same","spaces":{"s":"read"}}
        ]"""
        fixture(false, { path, body ->
            when (path) {
                "GET /api/connections/accounts" -> accounts
                "GET /api/oauth/requests/r" -> """{"id":"r","client":{"id":"adc_new","name":"Same","kind":"registered"},"redirectHost":"localhost","requestedScope":"edit","expiresAt":"2099-01-01T00:00:00Z"}"""
                "POST /api/oauth/requests/r/approve" -> {
                    assertEquals(setOf("accountId", "permissions", "expiresInDays"), body.keys)
                    assertEquals("known", body.value("accountId"))
                    assertEquals("""{"spaces":{},"manageGlobalLibrary":false}""", body["permissions"].toString())
                    """{"redirectTo":"http://localhost/callback"}"""
                }
                else -> fail(path)
            }
        }) {
            val fresh = adminRequest("r")
            val known = fresh.copy(client = fresh.client.copy(id = "adc_old"))
            val metadata = fresh.copy(client = fresh.client.copy(id = "https://docs.example/client", kind = "metadata_document"))
            val link = AdminGrant(accountId = "known")
            assertEquals("edit", fresh.requestedScope)
            assertEquals("http://localhost/callback", decideAdminRequest(fresh, link))
            assertEquals("http://localhost/callback", decideAdminRequest(known, link))
            assertFails { decideAdminRequest(metadata, link) }
            assertFails { decideAdminRequest(fresh.copy(client = fresh.client.copy(id = "bad")), link) }
            assertFails { decideAdminRequest(fresh, link.copy(accountId = "script")) }
            assertFails { decideAdminRequest(fresh, link.copy(accountId = "missing")) }
            assertFails { decideAdminRequest(known, link.copy(accountId = "script")) }
            assertFails { decideAdminRequest(known, link.copy(spaces = mapOf("s" to "read"))) }
            assertFails { decideAdminRequest(known, AdminGrant(mapOf("s" to "comment"))) }
            val entries = adminAccounts()
            val session = Json.parseToJsonElement(connection).adminValue<AdminConnection>().copy(kind = "agent", name = "Same")
            assertNull(accountFor(entries, session))
            assertNull(accountFor(entries, session.copy(clientId = "adc_new")))
            assertEquals("known", accountFor(entries, session.copy(clientId = "adc_old"))?.id)
            assertFails { decideAdminRequest(fresh.copy(session = Any()), null) }
        }
    }

    @Test
    fun revokedAndExpiredConnectionsStayVisibleAfterActiveOnes() = runTest {
        val expired = connection.replace("2099-", "2001-").replace("\"c\"", "\"expired\"")
        val revoked = connection.dropLast(1).replace("\"c\"", "\"revoked\"") +
            ""","lastUsedAt":"2026-03-02T00:00:00Z","revokedAt":"2026-03-03T00:00:00Z"}"""
        fixture(false, { path, _ ->
            assertEquals("GET /api/connections", path)
            "[$expired,$revoked,$connection]"
        }) {
            val sessions = adminConnections()
            assertEquals(listOf("c", "revoked", "expired"), sessions.map { it.id })
            assertFalse(sessions.first().active(kotlin.time.Instant.parse(sessions.first().expiresAt)))
        }
    }

    @Test
    fun invalidGrantsAndUnknownConnectionKindsAreRejected() = runTest {
        fixture(answer = { path, _ ->
            when (path) {
                "GET /api/connections" -> "[" + connection.replace("script", "other") + "]"
                "GET /api/connections/accounts" -> """[{"id":"a","clients":["adc_one"],"name":"Test","spaces":{"s":"owner"}}]"""
                "GET /api/oauth/requests/r" -> """{"id":"r","client":{"id":"adc_one","kind":"registered"},"requestedScope":"owner","redirectHost":"localhost","expiresAt":"2099-01-01T00:00:00Z"}"""
                else -> fail(path)
            }
        }) {
            assertFailsWith<IllegalStateException> { adminConnections() }
            assertFailsWith<IllegalStateException> { adminAccounts() }
            assertFailsWith<IllegalStateException> { adminRequest("r") }
        }
    }
}
