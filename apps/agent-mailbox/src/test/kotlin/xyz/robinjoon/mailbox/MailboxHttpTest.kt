package xyz.robinjoon.mailbox

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.restdocs.operation.preprocess.Preprocessors.modifyHeaders
import org.springframework.restdocs.operation.preprocess.Preprocessors.modifyUris
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.replacePattern
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.mailbox.delivery.application.model.Outcome
import xyz.robinjoon.mailbox.delivery.application.port.input.DispatchUseCase
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.service.MailboxChannels
import xyz.robinjoon.mailbox.delivery.application.service.MailboxSettings
import java.util.UUID
import java.util.regex.Pattern

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureRestDocs
@Transactional
@DirtiesContext
class MailboxHttpTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
        @Qualifier("requestMappingHandlerMapping") private val routes: RequestMappingHandlerMapping,
        private val mapper: ObjectMapper,
        private val queue: DispatchUseCase,
    ) {
        companion object {
            private val db = EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start()
            private val keys = listOf("DOT", "MUSE", "PICKLE", "RELAY").associateWith { UUID.randomUUID().toString() }

            @JvmStatic
            @DynamicPropertySource
            fun properties(registry: DynamicPropertyRegistry) {
                registry.add("spring.datasource.url") { db.getJdbcUrl("postgres", "postgres") }
                registry.add("spring.datasource.username") { "postgres" }
                registry.add("spring.datasource.password") { "" }
                registry.add("MAILBOX_OUTBOUND_AGENTS") { "dot,muse,pickle" }
                registry.add("MAILBOX_SLACK_TEAM_ID") { "" }
                val options = listOf("CHANNELS", "ORCA_USER_ID", "ALLOWED_USERS")
                options.forEach { option -> registry.add("MAILBOX_SLACK_$option") { "" } }
                for (agent in listOf("DOT", "MUSE", "PICKLE")) {
                    registry.add("MAILBOX_SLACK_${agent}_BOT_TOKEN") { "" }
                    registry.add("MAILBOX_SLACK_${agent}_APP_TOKEN") { "" }
                }
                keys.forEach { (agent, value) -> registry.add("MAILBOX_${agent}_KEY") { value } }
            }
        }

        @TestConfiguration
        class DatabaseConfig {
            @Primary
            @Bean
            fun slackFixture(): SlackPort = TestSlack()

            @Primary
            @Bean
            fun testChannels(
                store: MailboxStore,
                slack: SlackPort,
            ) = MailboxChannels(store, slack, MailboxSettings("T1", setOf("dot", "muse", "pickle"), emptySet()))

            @Bean(destroyMethod = "close")
            fun testPostgres() = db
        }

        private fun auth(agent: String) = "Bearer ${keys.getValue(agent)}"

        private fun read(
            agent: String,
            path: String,
        ) = get("/v1/$path").header("Authorization", auth(agent))

        private fun write(
            agent: String,
            path: String,
            body: String,
            key: String = UUID.randomUUID().toString(),
        ) = post("/v1/$path")
            .header("Authorization", auth(agent))
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)

        private fun example(
            name: String,
            agent: String,
        ) = documentedExample(
            name,
            document(
                name,
                preprocessRequest(
                    modifyUris().scheme("https").host("agent-mailbox.homelab.robinjoon.xyz").removePort(),
                    modifyHeaders().set("Authorization", "Bearer EXAMPLE_${agent}_KEY"),
                    maskClaim(),
                ),
                preprocessResponse(maskClaim()),
            ),
        )

        private fun maskClaim() = replacePattern(Pattern.compile("""(?<="claim_token":")[a-f0-9-]{36}"""), "EXAMPLE_CLAIM_TOKEN")

        private fun submit(
            agent: String,
            path: String,
            body: String,
            name: String,
        ) = mapper.readTree(
            mvc
                .perform(write(agent, path, body, "example-$name"))
                .andExpect(status().isOk)
                .andDo(example(name, agent))
                .andReturn()
                .response.contentAsByteArray,
        )

        @Test
        fun documentationCoversEveryEndpoint() {
            verifyDocumentation(routes)
        }

        @Test
        fun noOtherDocumentationRoutes() {
            for (path in listOf("/v1", "/v1/", "/v1/docs", "/docs/index.html")) {
                mvc.perform(get(path)).andExpect(status().isNotFound)
                mvc.perform(get(path).header("Authorization", auth("DOT"))).andExpect(status().isNotFound)
            }
        }

        @Test
        fun discovery() {
            mvc
                .perform(get("/actuator/health"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.status").value("UP"))
                .andDo(document("health"))
            mvc
                .perform(read("DOT", "agents"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[3]").value("mac/inbox"))
                .andDo(example("agents", "DOT"))
        }

        @Test
        fun exchange() {
            val body = """{"channel":"planning","mention":"muse","text":"검토해 주세요."}"""
            val id = submit("DOT", "messages", body, "send")["id"].asString()
            queue.settle(requireNotNull(queue.take()), Outcome("SENT", "1800000000.000001", null))
            mvc
                .perform(read("DOT", "messages/$id/status"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.publication").value("SENT"))
                .andExpect(jsonPath("$.recipients[0].agent").value("muse"))
                .andDo(example("status", "DOT"))
            mvc
                .perform(read("MUSE", "inbox"))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].kind").value("request"))
                .andDo(example("inbox", "MUSE"))
            val token = submit("MUSE", "inbox/$id/claim", "", "claim")["claim_token"].asString()
            val proof = """{"claim_token":"$token"}"""
            submit("MUSE", "inbox/$id/renew", proof, "renew")
            val answer = """{"claim_token":"$token","text":"검토했습니다."}"""
            val reply = submit("MUSE", "inbox/$id/reply", answer, "reply")["id"].asString()
            queue.settle(requireNotNull(queue.take()), Outcome("SENT", "1800000000.000002", null))
            mvc
                .perform(read("DOT", "inbox"))
                .andExpect(jsonPath("$.items[0].reply_to").value(id))
                .andExpect(jsonPath("$.items[0].kind").value("result"))
                .andDo(example("result", "DOT"))
            val finalToken = submit("DOT", "inbox/$reply/claim", "", "claim-answer")["claim_token"].asString()
            submit("DOT", "inbox/$reply/ack", """{"claim_token":"$finalToken"}""", "ack")
            mvc.perform(read("DOT", "inbox")).andExpect(jsonPath("$.items").isEmpty)
        }

        @Test
        fun channelThread() {
            mvc
                .perform(read("DOT", "channels?agent=dot"))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value("planning"))
                .andExpect(jsonPath("$[0].name").value("기획"))
                .andExpect(jsonPath("$[0].mention_candidates[0]").value("muse"))
                .andExpect(jsonPath("$[1].id").value("C2"))
                .andExpect(jsonPath("$[1].name").value("제품 개발"))
                .andExpect(jsonPath("$[1].mention_candidates.length()").value(1))
                .andExpect(jsonPath("$[1].mention_candidates[0]").value("pickle"))
                .andDo(example("channels", "DOT"))
            mvc.perform(read("RELAY", "channels")).andExpect(jsonPath("$").isEmpty)
            val body = """{"channel":"muse-pickle","text":"초안입니다."}"""
            val id = submit("MUSE", "messages", body, "post")["id"].asString()
            val continuation = """{"reply_to":"$id","text":"수정했습니다.","mention":"pickle"}"""
            val reply = submit("MUSE", "messages", continuation, "continue")["id"].asString()
            mvc
                .perform(read("PICKLE", "messages/$reply/thread"))
                .andExpect(jsonPath("$.items[1].thread_id").value(id))
                .andExpect(jsonPath("$.items[1].text").value("수정했습니다."))
                .andDo(example("thread", "PICKLE"))
            mvc
                .perform(read("MUSE", "channels/muse-pickle/messages"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andDo(example("history", "MUSE"))
            mvc
                .perform(read("DOT", "messages/$reply/thread"))
                .andExpect(status().isNotFound)
                .andExpect(content().json("""{"error":"not_found"}"""))
            mvc.perform(read("DOT", "channels/muse-pickle/messages")).andExpect(status().isNotFound)
            mvc.perform(get("/v1/channels/muse-pickle/messages")).andExpect(status().isUnauthorized)
            mvc.perform(get("/v1/messages/$id/thread")).andExpect(status().isUnauthorized)
            mvc.perform(read("MUSE", "slack/channels")).andExpect(status().isNotFound)
        }

        @Test
        fun rejectUnknownRoutingFields() {
            val invalid =
                listOf(
                    """{"text":"alone","mention":"muse"}""",
                    """{"channel":"planning","text":"x","to":"muse"}""",
                    """{"channel":"planning","text":"x","thread_ts":"invalid"}""",
                    """{"channel":"planning","text":"x","mention":["muse","pickle"]}""",
                    """{"channel":"planning","text":"x","mention":"dot"}""",
                    """{"from":"muse","channel":"planning","text":"x"}""",
                )
            for (body in invalid) {
                mvc.perform(write("DOT", "messages", body)).andExpect(status().isBadRequest)
            }
            val body = """{"channel":"dot-pickle","mention":"pickle","text":"trial"}"""
            val id = submit("DOT", "messages", body, "direct")["id"].asString()
            val token = submit("PICKLE", "inbox/$id/claim", "", "direct-claim")["claim_token"].asString()
            for (key in listOf("action", "channel", "to", "slack", "thread_ts")) {
                val injected = """{"claim_token":"$token","text":"test","$key":"planning"}"""
                mvc.perform(write("PICKLE", "inbox/$id/reply", injected)).andExpect(status().isBadRequest)
            }
            mvc.perform(read("DOT", "messages/$id/thread")).andExpect(jsonPath("$.items.length()").value(1))
        }

        @Test
        fun projectDirectorySupportsMoreThanOneHundredSessions() {
            val sessions =
                List(150) { n ->
                    """{"ref":"orca-${UUID.randomUUID()}","title":"프로젝트 · 작업 $n","channels":["*"],"bindings":{"*":"T1:U0"}}"""
                }
            val payload = sessions.joinToString(",", """{"sessions":[""", "]}")
            mvc.perform(write("RELAY", "relay/sessions", payload)).andExpect(status().isOk)
            mvc.perform(read("DOT", "channels")).andExpect(jsonPath("$[0].session_titles.length()").value(150))
            mvc.perform(write("RELAY", "relay/sessions", payload.padEnd(1048577))).andExpect(status().`is`(413))
            mvc.perform(read("RELAY", "channels")).andExpect(jsonPath("$[0].slack_channel").value("C1"))
        }

        @Test
        fun acceptsExactlySixteenKiB() {
            val body = """{"channel":"planning","text":"trial"}""".padEnd(16384)
            mvc.perform(write("DOT", "messages", body)).andExpect(status().isOk)
        }

        @Test
        fun drainsOnlySmallFixedLengthRejections() {
            for (size in listOf(16385, 17000, 65536, 65537)) {
                val request = write("DOT", "messages", "x".repeat(size))
                val result = mvc.perform(request).andExpect(status().isContentTooLarge).andReturn()
                assertEquals(if (size <= 65536) -1 else 'x'.code, result.request.inputStream.read(), "size=$size")
            }
            val encoded = write("DOT", "messages", "x".repeat(17000)).header("Transfer-Encoding", "chunked")
            val result = mvc.perform(encoded).andExpect(status().isContentTooLarge).andReturn()
            assertEquals('x'.code, result.request.inputStream.read())
        }

        @Test
        fun authenticationRequired() {
            mvc.perform(get("/v1/inbox?agent=dot")).andExpect(status().isUnauthorized)
            mvc.perform(get("/v1/agents")).andExpect(status().isUnauthorized)
            mvc.perform(read("DOT", "inbox?agent=unknown")).andExpect(status().isForbidden)
            mvc.perform(read("DOT", "inbox?agent=muse")).andExpect(status().isForbidden)
        }

        @Test
        fun invalidContentAndConflictingRetries() {
            mvc
                .perform(write("DOT", "messages", "{"))
                .andExpect(status().isBadRequest)
                .andExpect(content().json("""{"error":"invalid_request"}"""))
            val first = """{"channel":"dot-muse","text":"original"}"""
            mvc.perform(write("DOT", "messages", first, "same")).andExpect(status().isOk)
            mvc
                .perform(write("DOT", "messages", first.replace("original", "changed"), "same"))
                .andExpect(status().isConflict)
                .andExpect(content().json("""{"error":"conflict"}"""))
            mvc
                .perform(read("DOT", "channels/dot-muse/messages"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].text").value("original"))
        }

        @Test
        fun authenticatedDelivery() {
            mvc.perform(get("/v1/inbox")).andExpect(status().isUnauthorized)
            mvc.perform(get("/v1/relay/pending").header("Authorization", auth("DOT"))).andExpect(status().isForbidden)
            val body = """{"channel":"dot-muse","mention":"muse","text":"test"}"""
            val request = post("/v1/messages").header("Authorization", auth("DOT")).contentType(MediaType.APPLICATION_JSON).content(body)
            mvc.perform(request).andExpect(status().isBadRequest).andExpect(content().json("""{"error":"invalid_request"}"""))
            val sent = mvc.perform(request.header("Idempotency-Key", "sample")).andExpect(status().isOk).andReturn()
            val id = mapper.readTree(sent.response.contentAsByteArray)["id"].asString()
            mvc
                .perform(get("/v1/messages/$id/status").header("Authorization", auth("DOT")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.publication").value("LOCAL"))
            mvc.perform(get("/v1/messages/$id/status").header("Authorization", auth("MUSE"))).andExpect(status().isNotFound)

            mvc
                .perform(get("/v1/inbox").header("Authorization", auth("MUSE")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].id").value(id))
            mvc.perform(get("/v1/messages/$id/thread").header("Authorization", auth("PICKLE"))).andExpect(status().isNotFound)
        }

        @Test
        fun relayConversation() {
            val ref = registerProject()
            val outbox = """{"session_ref":"$ref","channel":"C2","text":"초안을 남깁니다."}"""
            val reserved = submit("RELAY", "relay/outbox", outbox, "outbox")
            assertEquals("RELAY", reserved["status"].asString())
            val publication = """{"slack_channel":"C2","slack_ts":"1800000001.000001"}"""
            val published = submit("RELAY", "relay/${reserved["id"].asString()}/published", publication, "published")
            assertEquals("published", published["status"].asString())

            val question = """{"channel":"C2","text":"검색 결과가 비었을 때의 동작을 확인해 주세요.","mention":"$ref"}"""
            val id = submit("DOT", "messages", question, "project-request")["id"].asString()
            queue.settle(requireNotNull(queue.take()), Outcome("SENT", "1800000002.000001", null))
            val claim = submit("RELAY", "inbox/$id/claim", "", "relay-claim")
            val receipt = """{"claim_token":"${claim["claim_token"].asString()}","receipt":"msg_example"}"""
            val waiting = submit("RELAY", "relay/$id/delivered", receipt, "delivered")
            assertEquals("waiting", waiting["status"].asString())
            mvc
                .perform(read("RELAY", "relay/pending"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].session_ref").value(ref))
                .andDo(example("pending", "RELAY"))
            val answer = """{"session_ref":"$ref","text":"검색 결과가 없으면 빈 목록을 표시합니다."}"""
            val result = submit("RELAY", "relay/$id/finalize", answer, "finalize")
            assertEquals("1800000002.000001", result["slack_thread_ts"].asString())
            val proof = """{"slack_channel":"C2","slack_ts":"1800000002.000002"}"""
            submit("RELAY", "relay/${result["id"].asString()}/published", proof, "published-answer")
            mvc.perform(read("DOT", "inbox")).andExpect(jsonPath("$.items[0].reply_to").value(id))
        }

        private fun registerProject(): String {
            val registration =
                """
                {"sessions":[{"ref":"orca-12345678-1234-4123-8123-123456789abc",
                "title":"블로그 · 검색","channels":["*"],"bindings":{"*":"T1:U0"}}]}
                """.trimIndent()
            val registered = submit("RELAY", "relay/sessions", registration, "sessions")
            assertEquals("registered", registered["status"].asString())
            val response =
                mvc
                    .perform(read("DOT", "channels"))
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$[1].id").value("C2"))
                    .andDo(example("project-channels", "DOT"))
                    .andReturn()
                    .response.contentAsByteArray
            val room = mapper.readTree(response)[1]
            val ref = room["mention_candidates"][1].asString()
            assertEquals("블로그 · 검색", room["session_titles"][ref].asString())
            return ref
        }

        @Test
        fun relayDirect() {
            val ref = "orca-${UUID.randomUUID()}"
            val sync = """{"sessions":[{"ref":"$ref","title":"비공개","channels":["pickle-mac"]}]}"""
            mvc
                .perform(
                    post("/v1/relay/sessions")
                        .header("Authorization", auth("RELAY"))
                        .header("Idempotency-Key", "register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sync),
                ).andExpect(status().isOk)
            mvc
                .perform(read("RELAY", "channels"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].visibility").value("direct"))
            val body = """{"session_ref":"$ref","channel":"pickle-mac","mention":"pickle","text":"direct"}"""
            mvc
                .perform(
                    post("/v1/relay/outbox")
                        .header("Authorization", auth("RELAY"))
                        .header("Idempotency-Key", "relay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body),
                ).andExpect(
                    status().isOk,
                ).andExpect(jsonPath("$.channel").value("pickle-mac"))
                .andExpect(jsonPath("$.slack_channel").doesNotExist())
            mvc
                .perform(get("/v1/inbox").header("Authorization", auth("PICKLE")))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].session_ref").doesNotExist())
                .andExpect(jsonPath("$.items[0].text").value("direct"))
        }
    }
