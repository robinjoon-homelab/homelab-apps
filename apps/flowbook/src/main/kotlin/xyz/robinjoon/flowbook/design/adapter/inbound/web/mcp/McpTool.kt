package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import io.modelcontextprotocol.spec.McpSchema
import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.Requester

/** `tools/list`에 나가는 설명. 에이전트가 대화마다 읽으므로 짧게 적고 자세한 문법은 `grammar`로 미룬다. */
internal class ToolDefinition(
    val name: String,
    private val description: String,
    val properties: Map<String, Map<String, Any>>,
    private val required: List<String>,
    private val readOnly: Boolean,
) {
    fun toTool(): McpSchema.Tool =
        McpSchema.Tool
            .builder()
            .name(name)
            .description(description)
            .inputSchema(
                compact("type" to "object", "properties" to properties, "required" to required) + ("additionalProperties" to false),
            ).annotations(McpSchema.ToolAnnotations(null, readOnly, false, true, false, null))
            .build()
}

internal interface McpTool {
    val definition: ToolDefinition

    /** 돌려준 값을 공백 없는 JSON 글 하나로 보낸다. */
    fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?>
}

internal fun string(description: String? = null): Map<String, Any> = compact("type" to "string", "description" to description)

internal fun integer(description: String? = null): Map<String, Any> = compact("type" to "integer", "description" to description)

internal fun boolean(description: String? = null): Map<String, Any> = compact("type" to "boolean", "description" to description)

internal fun objects(description: String): Map<String, Any> =
    mapOf("type" to "array", "description" to description, "items" to mapOf("type" to "object"))
