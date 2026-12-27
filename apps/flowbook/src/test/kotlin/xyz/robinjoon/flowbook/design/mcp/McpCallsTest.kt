package xyz.robinjoon.flowbook.design.mcp

import io.modelcontextprotocol.common.McpTransportContext
import io.modelcontextprotocol.spec.McpSchema
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.JsonInput
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpCalls
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.ToolDefinition
import xyz.robinjoon.flowbook.design.application.model.Requester
import java.security.Principal
import java.util.UUID

@ExtendWith(OutputCaptureExtension::class)
class McpCallsTest {
    private val connection = UUID.randomUUID()
    private val caller = Caller(CallerKind.AGENT, "owner", CallerPermission.READ, emptySet(), connection, "claude-code")

    @Test
    fun `요청자는 principal에서 바로 꺼내거나 Spring Security의 인증 객체에서 꺼낸다`() {
        val direct = CallerPrincipal(caller)
        val expected = """{"key":"agent:$connection","editor":false}"""

        assertThat(answer(direct)).isEqualTo(expected)
        assertThat(answer(UsernamePasswordAuthenticationToken(direct, null, emptyList()))).isEqualTo(expected)
        assertThat(
            answer(CallerPrincipal(Caller(CallerKind.HUMAN, "owner", CallerPermission.EDIT))),
        ).isEqualTo("""{"key":"human:owner","editor":true}""")
    }

    @Test
    fun `예상하지 못한 실패는 원문을 답에도 로그에도 남기지 않는다`(output: CapturedOutput) {
        val secret = "private-${UUID.randomUUID()}"

        val answer = answer(CallerPrincipal(caller)) { throw IllegalStateException(secret, IllegalArgumentException("SQL $secret")) }

        assertThat(answer).isEqualTo("""{"error":"internal"}""")
        assertThat(output.all).doesNotContain(secret).contains("probe 실패", "java.lang.IllegalArgumentException")
    }

    @Test
    fun `인증을 거치지 않은 요청은 도구에 닿지 못한다`() {
        assertThat(answer(null)).isEqualTo("""{"error":"internal"}""")
    }

    private fun answer(
        principal: Principal?,
        call: (Requester) -> Map<String, Any?> = { mapOf("key" to it.key, "editor" to it.editor) },
    ): String {
        val tool =
            object : McpTool {
                override val definition = ToolDefinition("probe", "시험", emptyMap(), emptyList(), true)

                override fun call(
                    input: JsonInput,
                    requester: Requester,
                ) = call(requester)
            }
        val context = McpTransportContext.create(principal?.let { mapOf<String, Any>(McpCalls.PRINCIPAL to it) }.orEmpty())
        val request = McpSchema.CallToolRequest("probe", emptyMap<String, Any>())
        val result = McpCalls(JsonMapper.builder().build()).specification(tool).callHandler().apply(context, request)
        return result
            .content()
            .filterIsInstance<McpSchema.TextContent>()
            .single()
            .text()
    }
}
