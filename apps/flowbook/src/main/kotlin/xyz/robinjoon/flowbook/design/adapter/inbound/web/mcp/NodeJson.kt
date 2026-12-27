package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.graph.Branch
import xyz.robinjoon.flowbook.design.domain.flow.graph.Description
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Opening
import xyz.robinjoon.flowbook.design.domain.flow.graph.Outcome
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger

/** 노드를 기본값을 뺀 짧은 JSON으로 적고 읽는다. 읽은 값을 그대로 다시 보낼 수 있다. */
internal object NodeJson {
    private val simpleKinds =
        mapOf(
            "start" to NodeKind.Start,
            "decision" to NodeKind.Decision,
            "process" to NodeKind.Process,
            "external" to NodeKind.External,
            "end" to NodeKind.End,
        )

    fun write(node: Node): Map<String, Any> =
        compact("id" to node.id.value) + kind(node.kind) +
            compact(
                "name" to node.description.name,
                "purpose" to node.description.purpose,
                "needs" to node.needs.map { it.code },
                "skip" to node.skips.mapKeys { it.key.name },
                "go" to node.transitions.map { transition(it, usualTrigger(node.kind)) },
            )

    private fun kind(kind: NodeKind): Map<String, Any> =
        when (kind) {
            is NodeKind.Screen -> {
                compact(
                    "kind" to "screen",
                    "content" to kind.content.takeIf { it != ScreenContent.NONE }?.code,
                    "frame" to kind.frame?.code,
                )
            }

            is NodeKind.State -> {
                compact("kind" to "state", "of" to kind.screen.value, "state" to kind.kind.code)
            }

            else -> {
                compact("kind" to simpleKinds.entries.first { it.value == kind }.key)
            }
        }

    private fun transition(
        transition: Transition,
        usual: Trigger,
    ): Map<String, Any> =
        compact(
            "id" to transition.id.value,
            "to" to transition.to.value,
            "label" to transition.label.takeIf { it.isNotEmpty() },
            "by" to transition.trigger.takeIf { it != usual }?.code,
            "result" to
                transition.branch.outcome
                    .takeIf { it != Outcome.NEXT }
                    ?.code,
            "when" to transition.branch.condition,
            "open" to transition.opening.takeIf { it != Opening.PAGE }?.code,
        )

    fun read(json: JsonInput): Node {
        json.allow("id", "kind", "content", "frame", "of", "state", "name", "purpose", "needs", "skip", "go")
        val kind = kind(json)
        return Node(
            id = NodeId(json.text("id")),
            kind = kind,
            description = Description(json.text("name"), json.textOrNull("purpose").orEmpty()),
            needs = json.choices<Role>("needs").toSet(),
            skips = skips(json),
            transitions = json.children("go").map { transition(it, usualTrigger(kind)) },
        )
    }

    private fun kind(json: JsonInput): NodeKind =
        when (val kind = json.text("kind")) {
            "screen" -> NodeKind.Screen(json.choice("content", ScreenContent.NONE), json.choiceOrNull("frame"))
            "state" -> NodeKind.State(NodeId(json.text("of")), json.choice("state"))
            else -> simpleKinds[kind] ?: throw InvalidInputException(json.path("kind"), listOf("screen", "state") + simpleKinds.keys)
        }

    private fun skips(json: JsonInput): Map<GapRule, String> {
        val allowed = GapRule.entries.filter { it.skippable }
        return json
            .values("skip")
            .map { (name, reason) ->
                val rule =
                    allowed.firstOrNull { it.name == name } ?: throw InvalidInputException(json.path("skip/$name"), allowed.map { it.name })
                rule to reason.orEmpty()
            }.toMap()
    }

    private fun transition(
        json: JsonInput,
        usual: Trigger,
    ): Transition {
        json.allow("id", "to", "label", "by", "result", "when", "open")
        return Transition(
            id = TransitionId(json.text("id")),
            to = NodeId(json.text("to")),
            trigger = json.choice("by", usual),
            label = json.textOrNull("label").orEmpty(),
            branch = Branch(json.choice("result", Outcome.NEXT), json.textOrNull("when")),
            opening = json.choice("open", Opening.PAGE),
        )
    }

    // 사용자는 화면과 상태에서만 이동을 일으킬 수 있다. 기다리는 상태는 대개 저절로 끝난다.
    private fun usualTrigger(kind: NodeKind): Trigger = if (kind.drawable && !kind.waiting) Trigger.USER else Trigger.SYSTEM
}
