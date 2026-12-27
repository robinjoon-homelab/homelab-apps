package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.application.model.ElementFilter
import xyz.robinjoon.flowbook.design.application.model.KitChoice
import xyz.robinjoon.flowbook.design.application.model.Question
import xyz.robinjoon.flowbook.design.application.model.ReadAim
import xyz.robinjoon.flowbook.design.application.model.ReadRequest
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.ReadUseCase
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId

internal class ReadTool(
    private val reading: ReadUseCase,
) : McpTool {
    override val definition =
        ToolDefinition(
            name = "read",
            description =
                "Ask 1-8 questions about a flow, or about a space's design system (kit). Answers keep the order. " +
                    "version in the answer is the base for write. With since equal to it you only get unchanged.",
            properties =
                mapOf(
                    "flow" to string("flow id"),
                    "space" to string("space id or slug, for its kit"),
                    "since" to integer("version you already have"),
                    "ask" to
                        objects(
                            "{q:status} stage and what is left; {q:graph,node?} nodes, or one with its neighbors; " +
                                "{q:screen,node,el?} body as you would write it; {q:rows,node} what is visible as [el,part,text,go]; " +
                                "{q:search,text?,part?,role?,go?} elements as node/el; {q:changes} what changed after since; " +
                                "{q:versions} the last 20 with who, when and why; " +
                                "{q:kit,version?:n|\"draft\",ids?:[],look?} parts and tokens, in full for ids; " +
                                "{q:grammar,topic?:node|screen|exception|state|kit|look|comment} how to write and what rules mean, " +
                                "needs no flow; without topic you get them all",
                        ),
                ),
            required = listOf("ask"),
            readOnly = true,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val asked = input.children("ask")
        if (asked.size !in 1..MAX_QUESTIONS) throw InvalidInputException("ask", listOf("1-$MAX_QUESTIONS questions"))
        val questions = asked.map(::question)
        val aim = aim(input)
        if (aim == null && questions.any { it != null }) throw InvalidInputException("flow", listOf("flow or space"))
        if (aim == null && input.has("since")) throw InvalidInputException("since", listOf("with flow or space"))
        if (aim == null) return mapOf("answers" to asked.map(::grammar))
        val result = reading.read(requester, ReadRequest(aim, input.intOrNull("since"), questions.filterNotNull()))
        val answers = result.answers?.iterator() ?: return mapOf("version" to result.version, "unchanged" to true)
        return mapOf(
            "version" to result.version,
            "answers" to
                asked.zip(questions) { json, question ->
                    if (question ==
                        null
                    ) {
                        grammar(json)
                    } else {
                        AnswerJson.write(answers.next(), json)
                    }
                },
        )
    }

    private fun aim(input: JsonInput): ReadAim? =
        when {
            input.has("flow") && input.has("space") -> throw InvalidInputException("space", listOf("flow or space, not both"))
            input.has("flow") -> ReadAim.OfFlow(input.flow())
            input.has("space") -> ReadAim.OfSpace(input.text("space"))
            else -> null
        }

    /** 문법은 흐름을 읽지 않고 답하므로 null이다. */
    private fun question(json: JsonInput): Question? =
        when (json.text("q")) {
            "status" -> Question.Status.also { json.allow("q") }

            "graph" -> Question.GraphAround(json.allow("q", "node").textOrNull("node")?.let(::NodeId))

            "screen" -> Question.ScreenText(NodeId(json.allow("q", "node", "el").text("node")), json.textOrNull("el")?.let(::ElementId))

            "rows" -> Question.Rows(NodeId(json.allow("q", "node").text("node")))

            "search" -> Question.Search(filter(json.allow("q", "text", "part", "role", "go")))

            "kit" -> Question.Kit(choice(json.allow("q", "version", "ids", "look")))

            "changes" -> Question.Changes.also { json.allow("q") }

            "versions" -> Question.Versions.also { json.allow("q") }

            "grammar" -> null.also { json.allow("q", "topic") }

            else -> throw InvalidInputException(
                json.path("q"),
                listOf("status", "graph", "screen", "rows", "search", "kit", "changes", "versions", "grammar"),
            )
        }

    private fun filter(json: JsonInput) =
        ElementFilter(
            text = json.textOrNull("text"),
            part = json.textOrNull("part"),
            role = json.textOrNull("role")?.let { json.choiceOf<Role>(it, "role") },
            transition = json.textOrNull("go")?.let(::TransitionId),
        )

    private fun choice(json: JsonInput): KitChoice =
        when {
            !json.has("version") -> KitChoice.Usual
            json.raw("version")?.asString() == "draft" -> KitChoice.Draft
            else -> KitChoice.Released(json.int("version"))
        }

    private fun grammar(json: JsonInput): Map<String, Any?> =
        mapOf(
            "grammar" to
                (
                    json.textOrNull("topic")?.let { Grammar.topic(it) ?: throw InvalidInputException(json.path("topic"), Grammar.topics) }
                        ?: Grammar.all
                ),
        )

    private companion object {
        const val MAX_QUESTIONS = 8
    }
}
