package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.flag
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.application.model.FindRequest
import xyz.robinjoon.flowbook.design.application.model.FlowCursor
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.FindUseCase
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.space.GitRemote
import java.util.UUID

internal class FindTool(
    private val finding: FindUseCase,
) : McpTool {
    override val definition =
        ToolDefinition(
            name = "find",
            description = "Find spaces and flows. Start here with your repository's git remote.",
            properties =
                mapOf(
                    "remote" to string("git remote URL"),
                    "space" to string("space id or slug"),
                    "text" to string("in names, titles, paths"),
                    "trashed" to boolean("list the trash"),
                    "cursor" to string("next from the last answer"),
                ),
            required = emptyList(),
            readOnly = true,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val request =
            FindRequest(
                remote = input.textOrNull("remote")?.let(GitRemote::of),
                space = input.textOrNull("space"),
                text = input.textOrNull("text"),
                trashed = input.flag("trashed"),
                after = input.textOrNull("cursor")?.let(::cursor),
            )
        val listing = finding.find(requester, request)
        return mapOf(
            "spaces" to listing.spaces.map { mapOf("id" to it.id.toString(), "name" to it.name, "slug" to it.slug) },
            "flows" to
                listing.flows.map {
                    mapOf(
                        "id" to it.id.toString(),
                        "space" to it.space.toString(),
                        "path" to it.label.path,
                        "title" to it.label.title,
                        "stage" to it.stage.code,
                        "version" to it.version,
                    )
                },
        ) + compact("next" to listing.next?.let { "${it.path}:${it.id}" })
    }

    private fun cursor(text: String): FlowCursor {
        val id = runCatching { UUID.fromString(text.substringAfterLast(':')) }.getOrNull() ?: throw InvalidInputException("cursor")
        return FlowCursor(text.substringBeforeLast(':'), FlowId(id))
    }
}

/** 형식이 틀린 ID는 없는 흐름과 같다. */
internal fun JsonInput.flow(name: String = "flow"): FlowId =
    FlowId(
        runCatching { UUID.fromString(text(name)) }.getOrNull() ?: throw InvalidInputException(path(name), listOf("flow id")),
    )
