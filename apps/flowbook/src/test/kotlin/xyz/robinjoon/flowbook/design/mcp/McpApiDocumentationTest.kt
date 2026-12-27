package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.operation.preprocess.Preprocessors.modifyHeaders
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.operation.preprocess.Preprocessors.replacePattern
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.McpTest
import xyz.robinjoon.flowbook.support.McpTestServer
import xyz.robinjoon.flowbook.support.PostgresConfig
import java.util.UUID
import java.util.regex.Pattern

/** 도구 계약 문서의 예시를 실제 요청과 응답으로 만든다. */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureRestDocs
@Import(PostgresConfig::class, McpTestServer::class)
class McpApiDocumentationTest
    @Autowired
    constructor(
        private val mvc: MockMvc,
    ) {
        private val caller =
            McpClient.register(
                Caller(CallerKind.AGENT, "owner", CallerPermission.EDIT, connection = UUID.randomUUID(), client = "claude-code"),
            )
        private val uploadSecret = Pattern.compile("(?<=X-Upload-Token: )[\\w-]+")
        private val slug = "docs-${UUID.randomUUID().toString().take(8)}"

        @Test
        fun `연결과 도구 목록`() {
            val client = mapOf("name" to "claude-code", "version" to "2")
            val initialized =
                rpc(
                    "initialize",
                    "initialize",
                    mapOf(
                        "protocolVersion" to "2025-06-18",
                        "capabilities" to emptyMap<String, Any>(),
                        "clientInfo" to client,
                    ),
                )

            assertThat(initialized.path("instructions").asString()).contains("find", "kit", "graph", "screens", "state")
            assertThat(rpc("tools-list", "tools/list", emptyMap<String, Any>()).path("tools").size()).isEqualTo(6)
        }

        @Test
        fun `도구마다 요청과 응답의 예시를 남긴다`() {
            call("manage", "manage", "action" to "create_space", "name" to "메모", "slug" to slug, "remote" to "git@github.com:me/$slug.git")
            call("write-kit", "write", "kit" to slug, "base" to 0, "opId" to "kit-1", "ops" to McpTest.smallKit)
            val created =
                call(
                    "write-new",
                    "write",
                    "space" to slug,
                    "path" to "main",
                    "title" to "메모",
                    "opId" to "new-1",
                    "ops" to McpTest.graph,
                )
            val flow = created.path("id").asString()
            val first = McpTest.SCREEN_A
            call(
                "write-flow",
                "write",
                "flow" to flow,
                "base" to 1,
                "opId" to "a-1",
                "ops" to listOf(mapOf("screen" to "a", "body" to first)),
            )
            val ask =
                listOf(mapOf("q" to "status"), mapOf("q" to "rows", "node" to "a"), mapOf("q" to "screen", "node" to "a", "el" to "go"))
            call("read", "read", "flow" to flow, "ask" to ask)
            call("find", "find", "remote" to "https://github.com/me/$slug")

            val broken = listOf(mapOf("screen" to "b", "body" to "<label>둘째</label><ghost/>"))
            val rejected = call("rejected", "write", "flow" to flow, "base" to 2, "opId" to "b-1", "ops" to broken)
            assertThat(rejected.path("total").intValue()).isEqualTo(1)
            val late = listOf(mapOf("set" to "a/title", "inputs" to mapOf("text" to "늦은 수정")))
            val conflict = call("conflict", "write", "flow" to flow, "base" to 1, "opId" to "a-2", "ops" to late)
            assertThat(conflict.path("version").intValue()).isEqualTo(2)

            val opened = arrayOf("action" to "open", "flow" to flow, "at" to "a/title", "text" to "제목을 그대로 둘까요?", "opId" to "c-1")
            val thread = call("comment-open", "comment", *opened).path("thread").asString()
            val listed = call("comment-list", "comment", "action" to "list", "flow" to flow).path("threads")
            val last = listed.path(0).path("last").asString()
            val reply = arrayOf("thread" to thread, "text" to "그대로 두었습니다", "answered" to true, "last" to last, "opId" to "c-2")
            call("comment-reply", "comment", "action" to "reply", *reply)
            call("upload", "upload", "space" to slug, "description" to "첫 화면 사진")
        }

        private fun call(
            document: String,
            tool: String,
            vararg arguments: Pair<String, Any?>,
        ): JsonNode {
            val result = rpc(document, "tools/call", mapOf("name" to tool, "arguments" to mapOf(*arguments)))
            val answer =
                McpClient.json.readTree(
                    result
                        .path("content")
                        .path(0)
                        .path("text")
                        .asString(),
                )
            assertThat(answer.path("error").asString("")).isIn("", document)
            return answer
        }

        private fun rpc(
            document: String,
            method: String,
            params: Any,
        ): JsonNode {
            val body = McpClient.json.writeValueAsString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to method, "params" to params))
            val request =
                post("/mcp")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .header("Authorization", "Bearer $caller")
                    .content(body)
            val onlyContract = modifyHeaders().removeMatching("Content-Length|Host|X-.*|Cache-Control|Pragma|Expires|Vary")
            val response =
                mvc
                    .perform(request)
                    .andExpect(status().isOk)
                    .andDo(
                        document(
                            "mcp-$document",
                            preprocessRequest(prettyPrint(), onlyContract, modifyHeaders().set("Authorization", "Bearer ACCESS_TOKEN")),
                            preprocessResponse(replacePattern(uploadSecret, "UPLOAD_TOKEN"), prettyPrint(), onlyContract),
                        ),
                    ).andReturn()
                    .response
            return McpClient.json.readTree(response.contentAsByteArray).path("result")
        }
    }
