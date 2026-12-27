package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.FlowContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.Branch
import xyz.robinjoon.flowbook.design.domain.flow.graph.Description
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId

/** 디자인 시스템 버전은 다른 열에 번호로만 저장한다. */
internal object FlowContentJson {
    fun write(content: FlowContent): String =
        storedJson.writeValueAsString(
            mapOf(
                "frame" to content.frame.name,
                "nodes" to content.nodes.map(::node),
                "bodies" to content.bodies.entries.associate { (node, body) -> node.value to BodyJson.write(body) },
            ),
        )

    fun read(
        text: String,
        format: Int,
        kit: PartCatalog?,
    ): FlowContent {
        val json = readStored(text, format)
        return FlowContent(
            kit,
            json.items("nodes", ::node),
            json.entries("bodies", BodyJson::read).mapKeys {
                NodeId(it.key)
            },
            json.choice("frame"),
        )
    }

    private fun node(node: Node): Map<String, Any> =
        fields("id" to node.id.value) + kind(node.kind) +
            fields(
                "name" to node.description.name,
                "purpose" to node.description.purpose,
                "needs" to node.needs.map { it.name },
                "skips" to node.skips.mapKeys { it.key.name },
                "go" to node.transitions.map(::transition),
            )

    private fun kind(kind: NodeKind): Map<String, Any> =
        when (kind) {
            NodeKind.Start -> fields("kind" to "START")
            is NodeKind.Screen -> fields("kind" to "SCREEN", "content" to kind.content.name, "frame" to kind.frame?.name)
            is NodeKind.State -> fields("kind" to "STATE", "screen" to kind.screen.value, "state" to kind.kind.name)
            NodeKind.Decision -> fields("kind" to "DECISION")
            NodeKind.Process -> fields("kind" to "PROCESS")
            NodeKind.External -> fields("kind" to "EXTERNAL")
            NodeKind.End -> fields("kind" to "END")
        }

    private fun transition(transition: Transition): Map<String, Any> =
        fields(
            "id" to transition.id.value,
            "to" to transition.to.value,
            "by" to transition.trigger.name,
            "label" to transition.label,
            "outcome" to transition.branch.outcome.name,
            "when" to transition.branch.condition,
            "opening" to transition.opening.name,
        )

    private fun node(json: JsonNode): Node =
        Node(
            id = NodeId(json.text("id")),
            kind = kind(json),
            description = Description(json.text("name"), json.text("purpose")),
            needs = json.texts("needs").map { enumValueOf<Role>(it) }.toSet(),
            skips = skips(json),
            transitions = json.items("go", ::transition),
        )

    // 규칙이 없어지면 그 이유도 쓸모없다. 읽지 못하게 막지 않고 버린다.
    private fun skips(json: JsonNode): Map<GapRule, String> =
        json
            .entries("skips", JsonNode::asString)
            .mapNotNull { (name, reason) -> GapRule.entries.firstOrNull { it.name == name }?.let { it to reason } }
            .toMap()

    private fun kind(json: JsonNode): NodeKind =
        when (val kind = json.text("kind")) {
            "START" -> NodeKind.Start
            "SCREEN" -> NodeKind.Screen(json.choice("content"), json.textOrNull("frame")?.let { enumValueOf<Frame>(it) })
            "STATE" -> NodeKind.State(NodeId(json.text("screen")), json.choice("state"))
            "DECISION" -> NodeKind.Decision
            "PROCESS" -> NodeKind.Process
            "EXTERNAL" -> NodeKind.External
            "END" -> NodeKind.End
            else -> error("Stored node kind $kind is not supported.")
        }

    private fun transition(json: JsonNode): Transition =
        Transition(
            id = TransitionId(json.text("id")),
            to = NodeId(json.text("to")),
            trigger = json.choice("by"),
            label = json.text("label"),
            branch = Branch(json.choice("outcome"), json.textOrNull("when")),
            opening = json.choice("opening"),
        )
}
