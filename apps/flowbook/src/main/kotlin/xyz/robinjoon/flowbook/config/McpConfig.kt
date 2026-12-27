package xyz.robinjoon.flowbook.config

import io.modelcontextprotocol.common.McpTransportContext
import io.modelcontextprotocol.json.McpJsonMapper
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper
import io.modelcontextprotocol.server.McpServer
import io.modelcontextprotocol.server.McpStatelessSyncServer
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator
import io.modelcontextprotocol.spec.McpSchema
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.DependsOn
import org.springframework.web.servlet.function.RouterFunction
import org.springframework.web.servlet.function.ServerResponse
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.design.adapter.inbound.web.UploadController
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.CommentTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.FindTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.ManageTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpCalls
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpEnvelope
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpInstructions
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.McpTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.ReadTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.UploadTool
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.WriteTool
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.application.port.input.FindUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ManageUseCase
import xyz.robinjoon.flowbook.design.application.port.input.ReadUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteFlowUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteKitUseCase

/** 공식 MCP Java SDK를 상태 없는 Streamable HTTP로 연다. POST 하나에 JSON 하나로 답하고 세션을 두지 않는다. */
@Configuration(proxyBeanMethods = false)
class McpConfig {
    @Bean
    fun mcpJsonMapper(json: JsonMapper): McpJsonMapper = JacksonMcpJsonMapper(json)

    // 인증은 여기 오기 전에 끝난다. CLI 클라이언트는 Origin을 보내지 않으므로 Origin이 있는 브라우저 요청은 모두 거절한다.
    @Bean
    fun mcpTransport(mapper: McpJsonMapper): WebMvcStatelessServerTransport =
        WebMvcStatelessServerTransport
            .builder()
            .jsonMapper(mapper)
            .messageEndpoint("/mcp")
            .contextExtractor { request ->
                McpTransportContext.create(request.principal().map { mapOf<String, Any>(McpCalls.PRINCIPAL to it) }.orElse(emptyMap()))
            }.securityValidator(DefaultServerTransportSecurityValidator.builder().build())
            .build()

    // 도구는 아래에 적은 순서대로 tools/list에 나간다. internal 함수는 이름이 바뀌어 컴파일되므로 빈 이름을 따로 적는다.
    @Bean("mcpServer")
    internal fun mcpServer(
        transport: WebMvcStatelessServerTransport,
        mapper: McpJsonMapper,
        tools: List<McpTool>,
        json: JsonMapper,
    ): McpStatelessSyncServer =
        McpServer
            .sync(transport)
            .serverInfo(McpSchema.Implementation("screen-flows", "Screen Flows", "1"))
            .instructions(McpInstructions.TEXT)
            .capabilities(
                McpSchema.ServerCapabilities
                    .builder()
                    .tools(false)
                    .build(),
            ).tools(tools.map(McpCalls(json)::specification))
            .jsonMapper(mapper)
            .immediateExecution(true)
            // SDK는 틀린 입력에 서버 언어로 된 문장으로 답한다. 도구가 자리와 값을 짧은 JSON으로 알려 주게 한다.
            .validateToolInputs(false)
            .build()

    @Bean
    internal fun findTool(find: FindUseCase): McpTool = FindTool(find)

    @Bean
    internal fun readTool(read: ReadUseCase): McpTool = ReadTool(read)

    @Bean
    internal fun writeTool(
        flows: WriteFlowUseCase,
        kits: WriteKitUseCase,
    ): McpTool = WriteTool(flows, kits)

    @Bean
    internal fun commentTool(discuss: DiscussUseCase): McpTool = CommentTool(discuss)

    @Bean
    internal fun uploadTool(
        assets: AssetUseCase,
        settings: AccessSettings,
    ): McpTool = UploadTool(assets, settings.issuer + UploadController.PATH)

    @Bean
    internal fun manageTool(manage: ManageUseCase): McpTool = ManageTool(manage)

    // 서버를 만들 때 자신을 전송의 처리기로 등록하므로 경로는 그 뒤에 연다.
    @Bean
    @DependsOn("mcpServer")
    fun mcpRoutes(
        transport: WebMvcStatelessServerTransport,
        mapper: McpJsonMapper,
    ): RouterFunction<ServerResponse> = transport.routerFunction.filter(McpEnvelope(mapper))
}
