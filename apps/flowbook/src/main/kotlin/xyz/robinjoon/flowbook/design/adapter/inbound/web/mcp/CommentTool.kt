package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.flag
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.ThreadAction
import xyz.robinjoon.flowbook.design.application.port.input.DiscussUseCase
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import java.util.UUID

/** 사람이 남긴 말을 읽고 답한다. 해결했는지는 사람이 정하므로 그런 동작은 두지 않는다. */
internal class CommentTool(
    private val discussing: DiscussUseCase,
) : McpTool {
    // 동작마다 쓰는 값.
    private val actions =
        mapOf(
            "list" to listOf("flow", "status", "thread", "cursor"),
            "reply" to listOf("thread", "text", "answered", "last"),
            "answered" to listOf("thread", "last"),
            "open" to listOf("flow", "at", "version", "text"),
        )

    override val definition =
        ToolDefinition(
            name = "comment",
            description =
                "Comments people left on a flow. list(flow,status?,thread?,cursor?) open threads; reply(thread,text,answered?,last?); " +
                    "answered(thread,last) you are done, a person resolves; open(flow,at?,text,version?) asks something new.",
            properties =
                mapOf(
                    "action" to mapOf("type" to "string", "enum" to actions.keys.toList()),
                    "flow" to string(),
                    "thread" to string("thread id; list shows it in full"),
                    "status" to string("open (default), answered, resolved, all"),
                    "at" to string("node or node/el; omit for the whole flow"),
                    "version" to integer("version you looked at"),
                    "text" to string(),
                    "answered" to boolean("also mark answered, needs last"),
                    "last" to string("last from list: the newest comment you read"),
                    "cursor" to string("next from the last answer"),
                    "opId" to string("required except for list"),
                ),
            required = listOf("action"),
            readOnly = false,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val action = input.text("action")
        val used = actions[action] ?: throw InvalidInputException("action", actions.keys.toList())
        input.names.firstOrNull { it !in used && it != "action" && it != "opId" }?.let { throw InvalidInputException(it, used) }
        if (action == "list") return list(input, requester)
        val outcome = discussing.discuss(requester, change(action, input), RequestMarks.of(definition.name, input))
        return if (action == "open") mapOf("thread" to outcome.thread.id.toString()) else ThreadJson.outcome(outcome)
    }

    private fun change(
        action: String,
        input: JsonInput,
    ): ThreadAction =
        when (action) {
            "reply" -> reply(input)
            "answered" -> ThreadAction.Answer(input.thread(), input.last())
            else -> open(input)
        }

    private fun reply(input: JsonInput): ThreadAction {
        val answered = input.flag("answered")
        val read = if (answered || input.has("last")) input.last() else null
        return ThreadAction.Reply(input.thread(), input.text("text"), answered, read)
    }

    // 어디까지 읽었는지 모르면 그사이에 사람이 더한 말을 답한 것으로 만들 수 있다.
    private fun JsonInput.last(): CommentId =
        CommentId(
            textOrNull("last")?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                ?: throw InvalidInputException("last", listOf("last from list")),
        )

    private fun open(input: JsonInput): ThreadAction {
        val at = input.textOrNull("at")?.split('/').orEmpty()
        if (at.size > 2) throw InvalidInputException("at", listOf("node or node/el"))
        return ThreadAction.Open(
            flow = input.flow(),
            version = input.intOrNull("version"),
            node = at.getOrNull(0)?.let(::NodeId),
            element = at.getOrNull(1)?.let(::ElementId),
            body = input.text("text"),
        )
    }

    private fun list(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val threads = discussing.list(requester, input.flow())
        val cursor = input.textOrNull("cursor")
        if (input.has("thread")) {
            val thread = input.thread()
            return ThreadPages.comments(threads.firstOrNull { it.thread.id == thread } ?: throw NotFoundException("thread"), cursor)
        }
        val status = input.textOrNull("status") ?: ThreadStatus.OPEN.code
        val kept = if (status == ALL) ThreadStatus.entries.toSet() else setOf(input.choiceOf<ThreadStatus>(status, "status"))
        return ThreadPages.threads(threads, kept, cursor)
    }

    private companion object {
        const val ALL = "all"
    }
}

internal fun JsonInput.thread(name: String = "thread"): ThreadId =
    ThreadId(runCatching { UUID.fromString(text(name)) }.getOrNull() ?: throw InvalidInputException(path(name), listOf("thread id")))
