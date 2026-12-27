package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import io.modelcontextprotocol.server.McpStatelessServerFeatures
import io.modelcontextprotocol.spec.McpSchema
import org.springframework.security.core.Authentication
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.adapter.inbound.web.UnexpectedFailureExceptionHandler
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.domain.SpaceId
import java.security.Principal

/** 도구를 공식 MCP SDK에 연결한다. 프로토콜과 모르는 도구 이름은 SDK가 처리하고, 입력은 도구가 검사한다. */
internal class McpCalls(
    private val json: JsonMapper,
) {
    fun specification(tool: McpTool): McpStatelessServerFeatures.SyncToolSpecification =
        McpStatelessServerFeatures.SyncToolSpecification
            .builder()
            .tool(tool.definition.toTool())
            .callHandler { transport, request -> call(tool, transport.get(PRINCIPAL) as? Principal, request) }
            .build()

    private fun call(
        tool: McpTool,
        principal: Principal?,
        request: McpSchema.CallToolRequest,
    ): McpSchema.CallToolResult {
        val answer =
            UnexpectedFailureExceptionHandler.handle(tool.definition.name) {
                McpToolExceptionHandler.handle {
                    val input = JsonInput(json.valueToTree<JsonNode>(request.arguments().orEmpty()))
                    tool.call(
                        input.allow(
                            *tool.definition.properties.keys
                                .toTypedArray(),
                        ),
                        requester(principal),
                    )
                }
            }
        return McpSchema.CallToolResult
            .builder()
            .content(listOf(McpSchema.TextContent(json.writeValueAsString(answer))))
            .isError("error" in answer)
            .build()
    }

    // Spring Security를 거친 요청의 principal은 인증 객체이고 그 안에 요청자가 들어 있다.
    private fun requester(principal: Principal?): Requester {
        val found = principal as? CallerPrincipal ?: (principal as? Authentication)?.principal as? CallerPrincipal
        return checkNotNull(found) { "The request reached a tool without an authenticated caller." }.caller.requester()
    }

    private fun Caller.requester() =
        Requester(
            key = connection?.let { "agent:$it" } ?: "human:$login",
            login = login,
            client = client,
            editor = permission == CallerPermission.EDIT,
            spaces = spaces?.map(::SpaceId)?.toSet(),
        )

    companion object {
        /** 요청의 principal을 도구 호출까지 옮기는 자리. */
        const val PRINCIPAL = "principal"
    }
}
