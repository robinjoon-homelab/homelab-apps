package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.application.model.Management
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.ManageUseCase
import xyz.robinjoon.flowbook.design.domain.space.GitRemote

internal class ManageTool(
    private val managing: ManageUseCase,
) : McpTool {
    // 동작마다 쓰는 값. 쓰지 않을 값을 받아 두면 에이전트는 반영된 줄 안다.
    private val actions =
        mapOf(
            "create_space" to listOf("name", "slug", "remote"),
            "link_remote" to listOf("space", "remote"),
            "rename" to listOf("flow", "space", "name"),
            "move" to listOf("flow", "path"),
            "trash" to listOf("flow"),
            "untrash" to listOf("flow"),
            "restore" to listOf("flow", "version", "base"),
        )

    override val definition =
        ToolDefinition(
            name = "manage",
            description =
                "create_space(name,slug,remote?); link_remote(space,remote); rename(flow|space,name); move(flow,path); " +
                    "trash(flow); untrash(flow); restore(flow,version,base) saves an old version as a new one.",
            properties =
                mapOf(
                    "action" to mapOf("type" to "string", "enum" to actions.keys.toList()),
                    "flow" to string(),
                    "space" to string("id or slug"),
                    "name" to string("name or title"),
                    "slug" to string("lowercase letters, digits, hyphens"),
                    "remote" to string("git remote URL"),
                    "path" to string(),
                    "version" to integer(),
                    "base" to integer(),
                    "opId" to string("send to retry safely"),
                ),
            required = listOf("action"),
            readOnly = false,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val mark = if (input.has("opId")) RequestMarks.of(definition.name, input) else null
        return ReceiptJson.write(managing.manage(requester, management(input), mark))
    }

    private fun management(input: JsonInput): Management {
        val action = input.text("action")
        val used = actions[action] ?: throw InvalidInputException("action", actions.keys.toList())
        input.names.firstOrNull { it !in used && it != "action" && it != "opId" }?.let { throw InvalidInputException(it, used) }
        return when (action) {
            "create_space" -> Management.CreateSpace(input.text("name"), input.text("slug"), input.textOrNull("remote")?.let(GitRemote::of))
            "link_remote" -> Management.LinkRemote(input.text("space"), GitRemote.of(input.text("remote")))
            "rename" -> rename(input)
            "move" -> Management.MoveFlow(input.flow(), input.text("path"))
            "trash" -> Management.TrashFlow(input.flow())
            "untrash" -> Management.UntrashFlow(input.flow())
            else -> Management.RestoreFlow(input.flow(), input.int("version"), input.intOrNull("base"))
        }
    }

    private fun rename(input: JsonInput): Management =
        when {
            input.has("flow") && input.has("space") -> throw InvalidInputException("space", listOf("flow or space, not both"))
            input.has("flow") -> Management.RenameFlow(input.flow(), input.text("name"))
            else -> Management.RenameSpace(input.text("space"), input.text("name"))
        }
}
