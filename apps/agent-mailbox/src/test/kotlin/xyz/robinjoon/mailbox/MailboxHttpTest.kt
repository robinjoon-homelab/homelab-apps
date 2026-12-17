package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureRestDocs
class MailboxHttpTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
        private val mapper: ObjectMapper,
    ) {
        private fun submit(
            path: String,
            body: String,
            name: String,
        ) = mapper.readTree(
            mvc
                .perform(post("/v1/$path").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk)
                .andDo(document(name))
                .andReturn()
                .response.contentAsByteArray,
        )

        @Test
        fun anonymousGuide() {
            val guide = ClassPathResource("agent-guide.txt").getContentAsString(Charsets.UTF_8)
            for (path in listOf("/v1/docs", "/v1", "/v1/")) {
                mvc
                    .perform(get(path))
                    .andExpect(status().isOk)
                    .andExpect(content().contentType("text/plain;charset=UTF-8"))
                    .andExpect(content().string(guide))
            }
        }

        @Test
        fun exchange() {
            mvc.perform(get("/actuator/health")).andExpect(jsonPath("$.status").value("UP"))
            mvc.perform(get("/v1/agents")).andExpect(jsonPath("$[3]").value("mac/inbox"))
            val id = submit("messages?agent=dot", """{"to":"muse","text":"trial"}""", "send")["id"].asString()
            mvc.perform(get("/v1/inbox?agent=muse")).andExpect(jsonPath("$.items[0].id").value(id)).andDo(document("inbox"))
            val token = submit("inbox/$id/claim?agent=muse", "", "claim")["claim_token"].asString()
            val proof = """{"claim_token":"$token"}"""
            submit("inbox/$id/renew?agent=muse", proof, "renew")
            val reply = submit("inbox/$id/reply?agent=muse", """{"claim_token":"$token","text":"done"}""", "reply")["id"].asString()
            mvc.perform(get("/v1/inbox?agent=dot")).andExpect(jsonPath("$.items[0].reply_to").value(id))
            val finalToken = submit("inbox/$reply/claim?agent=dot", "", "claim-answer")["claim_token"].asString()
            submit("inbox/$reply/ack?agent=dot", """{"claim_token":"$finalToken"}""", "ack")
            mvc.perform(get("/v1/inbox?agent=dot")).andExpect(jsonPath("$.items").isEmpty)
        }

        @Test
        fun slackThread() {
            val id =
                submit("messages?agent=muse", """{"channel":"sandbox","text":"one","mention":"pickle"}""", "mention")["id"].asString()
            submit("messages?agent=muse", """{"channel":"sandbox","thread_ts":"$id","text":"two"}""", "thread")
            mvc
                .perform(get("/v1/slack/channels/sandbox/threads/$id?agent=pickle"))
                .andExpect(jsonPath("$.items[1].text").value("two"))
                .andDo(document("history"))
            mvc.perform(get("/v1/slack/channels/sandbox/messages?agent=dot")).andExpect(jsonPath("$.items[0].slack.ts").value(id))
            mvc.perform(get("/v1/slack/channels?agent=mac/inbox")).andExpect(status().isBadRequest)
        }

        @Test
        fun acceptsExactlySixteenKiB() {
            val body = """{"to":"pickle","text":"trial"}""".padEnd(16384)
            mvc
                .perform(post("/v1/messages?agent=dot").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk)
        }

        @Test
        fun drainsOnlySmallFixedLengthRejections() {
            for (size in listOf(16385, 17000, 65536, 65537)) {
                val request = post("/v1/messages?agent=dot").contentType(MediaType.APPLICATION_JSON).content("x".repeat(size))
                val result = mvc.perform(request).andExpect(status().isContentTooLarge).andReturn()
                assertEquals(if (size <= 65536) -1 else 'x'.code, result.request.inputStream.read(), "size=$size")
            }
            val encoded = post("/v1/messages?agent=dot").header("Transfer-Encoding", "chunked").content("x".repeat(17000))
            val result = mvc.perform(encoded).andExpect(status().isContentTooLarge).andReturn()
            assertEquals('x'.code, result.request.inputStream.read())
        }

        @Test
        fun invalidInput() {
            val request = "/v1/messages?agent=dot"
            mvc
                .perform(post(request).contentType(MediaType.APPLICATION_JSON).content("""{"from":"muse","to":"dot","text":"trial"}"""))
                .andExpect(status().isBadRequest)
            mvc.perform(get("/v1/inbox?agent=unknown")).andExpect(status().isBadRequest)
            mvc.perform(get("/v1/inbox")).andExpect(status().isBadRequest)
        }
    }
