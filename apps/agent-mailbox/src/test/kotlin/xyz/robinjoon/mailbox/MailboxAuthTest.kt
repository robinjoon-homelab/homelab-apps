package xyz.robinjoon.mailbox

import jakarta.servlet.DispatcherType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpMethod
import org.springframework.mock.env.MockEnvironment
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.mailbox.config.MailboxAuthConfig
import xyz.robinjoon.mailbox.delivery.adapter.inbound.web.MailboxAuthLimit
import xyz.robinjoon.mailbox.delivery.adapter.inbound.web.RequestSizeFilter

private val dot = "d".repeat(32)
private val relay = "r".repeat(32)

private fun credentials() =
    MockEnvironment()
        .withProperty("MAILBOX_DOT_KEY", dot)
        .withProperty("MAILBOX_MUSE_KEY", "m".repeat(32))
        .withProperty("MAILBOX_PICKLE_KEY", "p".repeat(32))
        .withProperty("MAILBOX_RELAY_KEY", relay)

@RestController
@Profile("auth-test-only")
class MailboxAuthProbe {
    @RequestMapping("/**")
    fun echo(
        @RequestParam agent: String?,
    ) = agent ?: "anonymous"
}

class MailboxAuthTest {
    private fun client(env: MockEnvironment) =
        MockMvcBuilders
            .standaloneSetup(MailboxAuthProbe())
            .addFilters<StandaloneMockMvcBuilder>(requireNotNull(MailboxAuthConfig().mailboxAuth(env).filter), RequestSizeFilter())
            .build()

    private val mvc = client(credentials())

    @Test
    fun invalidConfigurationStopsStartup() {
        val bad =
            listOf(
                MockEnvironment(),
                credentials().withProperty("MAILBOX_MUSE_KEY", ""),
                credentials().withProperty("MAILBOX_RELAY_KEY", dot),
                credentials().withProperty("MAILBOX_DOT_KEY", "d".repeat(31)),
                credentials().withProperty("MAILBOX_PICKLE_KEY", " ".repeat(32)),
            )
        for (env in bad) assertThrows(IllegalArgumentException::class.java) { MailboxAuthConfig().mailboxAuth(env) }
    }

    @Test
    fun legacySettingsCannotDisableAuthentication() {
        for (setting in listOf("MAILBOX_MODE", "mailbox.mode")) {
            val missing = MockEnvironment().withProperty(setting, "mock")
            assertThrows(IllegalArgumentException::class.java) { MailboxAuthConfig().mailboxAuth(missing) }
            val client = client(credentials().withProperty(setting, "mock"))
            client.perform(get("/v1/inbox?agent=muse")).andExpect(status().isUnauthorized)
            client.perform(post("/v1/messages?agent=dot")).andExpect(status().isUnauthorized)
            client.perform(get("/v1/relay/pending")).andExpect(status().isUnauthorized)
            client.perform(get("/v1/inbox").header("Authorization", "Bearer $dot")).andExpect(content().string("dot"))
        }
    }

    @Test
    fun onlyExactPublicReadsSkipAuthentication() {
        for (path in listOf("/v1/docs/index.html", "/actuator/health")) {
            mvc.perform(get(path)).andExpect(content().string("anonymous"))
            mvc.perform(post(path)).andExpect(status().isUnauthorized)
        }
        for (method in HttpMethod.values()) {
            mvc.perform(request(method, "/v1/agents")).andExpect(status().isUnauthorized)
        }
        mvc.perform(post("/v1/messages").content("x".repeat(17000))).andExpect(status().isUnauthorized)
    }

    @Test
    fun retiredDocumentsAlwaysReturnJsonNotFound() {
        for (path in listOf("/v1", "/v1/", "/v1/docs", "/docs/index.html")) {
            val authenticated = get(path).header("Authorization", "Bearer $dot")
            val invalid = get(path).header("Authorization", "invalid")
            for (read in listOf(get(path), authenticated, invalid)) {
                mvc
                    .perform(read)
                    .andExpect(status().isNotFound)
                    .andExpect(content().contentTypeCompatibleWith("application/json"))
                    .andExpect(content().string("""{"error":"not_found"}"""))
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(header().doesNotExist("WWW-Authenticate"))
            }
        }
    }

    @Test
    fun registrationPrecedesRequestBodyFiltersAndRejectsOtherDispatches() {
        val registration = MailboxAuthConfig().mailboxAuth(credentials())
        assertEquals(Int.MIN_VALUE + 1, registration.order)
        for (dispatch in DispatcherType.entries.filter { it != DispatcherType.REQUEST }) {
            val forwarded = get("/v1/docs/index.html").with { it.apply { dispatcherType = dispatch } }
            mvc.perform(forwarded).andExpect(status().isForbidden)
        }
        val nested = get("/nested/v1/relay/pending").contextPath("/nested").header("Authorization", "Bearer $dot")
        mvc.perform(nested).andExpect(status().isBadRequest)
        val delete = request(HttpMethod.DELETE, "/v1/inbox").header("Authorization", "Bearer $dot")
        mvc.perform(delete).andExpect(status().isMethodNotAllowed)
    }

    @Test
    fun exactlyOneBearerAndMatchingAddress() {
        val path = "/v1/inbox"
        val key = "Bearer $dot"
        for (bad in listOf("Basic $dot", "Bearer unknown", "$key,$key", "$key ")) {
            mvc.perform(get(path).header("Authorization", bad)).andExpect(status().isUnauthorized)
        }
        mvc.perform(get(path).header("Authorization", key, key)).andExpect(status().isUnauthorized)
        mvc.perform(get(path).header("Authorization", key)).andExpect(content().string("dot"))
        mvc.perform(post("$path?agent=dot").header("Authorization", key)).andExpect(content().string("dot"))
        mvc.perform(get("$path?agent=muse").header("Authorization", key)).andExpect(status().isForbidden)
        for (query in listOf("agent=dot&agent=muse", "agent=dot&agent=dot", "agent[]=muse", "cursor=x&cursor=y")) {
            mvc.perform(get("$path?$query").header("Authorization", key)).andExpect(status().isBadRequest)
        }
    }

    @Test
    fun relayRequiresMacIdentityAndCanonicalPath() {
        val path = "/v1/relay/pending"
        mvc.perform(get(path)).andExpect(status().isUnauthorized)
        mvc.perform(get(path).header("Authorization", "Bearer $dot")).andExpect(status().isForbidden)
        mvc.perform(get(path).header("Authorization", "Bearer $relay")).andExpect(content().string("mac/inbox"))
        mvc.perform(get("/v1/inbox?agent=dot").header("Authorization", "Bearer $relay")).andExpect(status().isForbidden)
        for (alias in listOf("/v1//relay", "/v1/relay;foo", "/v1/%72elay", "/v1/docs/../relay", "/v1/relay%2Fpending")) {
            val raw = get(path).with { it.apply { requestURI = alias } }.header("Authorization", "Bearer $dot")
            mvc.perform(raw).andExpect(status().isBadRequest)
        }
        val error = get(path).with { it.apply { dispatcherType = DispatcherType.ERROR } }
        mvc.perform(error).andExpect(status().isForbidden)
    }

    @Test
    fun sixtyCallsPerCredential() {
        val read = get("/v1/inbox").header("Authorization", "Bearer $dot")
        repeat(60) { mvc.perform(read).andExpect(status().isOk) }
        mvc.perform(read).andExpect(status().isTooManyRequests).andExpect(header().exists("Retry-After"))
        mvc.perform(get("/v1/inbox").header("Authorization", "Bearer $relay")).andExpect(status().isOk)
    }

    @Test
    fun rollingWindowRoundsUpUntilOldestCallExpires() {
        val limit = MailboxAuthLimit()
        repeat(60) { assertEquals(0L, limit.retryAfter("dot", 0L)) }
        assertEquals(60L, limit.retryAfter("dot", 1L))
        assertEquals(1L, limit.retryAfter("dot", 59999999999L))
        assertEquals(0L, limit.retryAfter("dot", 60000000000L))
    }
}
