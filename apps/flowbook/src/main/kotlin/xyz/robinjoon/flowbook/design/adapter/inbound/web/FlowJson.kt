package xyz.robinjoon.flowbook.design.adapter.inbound.web

import xyz.robinjoon.flowbook.design.application.model.FlowPage
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse

/** 웹이 읽는 흐름. 상태도 화면에 다른 점을 적용한 결과로 준다. */
internal object FlowJson {
    fun write(page: FlowPage): Map<String, Any> {
        val flow = page.flow
        return compact(
            "id" to flow.id.toString(),
            "space" to mapOf("slug" to page.space.slug, "name" to page.space.name),
            "path" to flow.label.path,
            "title" to flow.label.title,
            "version" to flow.version,
            "latest" to page.latest,
            "stage" to flow.stage.name,
            "release" to flow.content.kit?.version,
            "frame" to flow.content.frame.name,
            "gaps" to flow.gaps.map(::finding),
            "remaining" to (if (flow.gaps.isEmpty()) flow.remaining else emptyList()).map(::finding),
            "violations" to flow.violations.map(::finding),
            "warnings" to flow.warnings.map(::finding),
            "nodes" to flow.graph.nodes.map(::node),
            "bodies" to
                flow.graph.nodes
                    .mapNotNull { body(flow, it.id) }
                    .toMap(),
        )
    }

    private fun finding(finding: Finding) = compact("rule" to finding.rule.name, "at" to finding.target, "values" to finding.values)

    private fun node(node: Node): Map<String, Any> =
        compact("id" to node.id.value, "kind" to kind(node.kind)) + details(node.kind) +
            compact(
                "name" to node.description.name,
                "purpose" to node.description.purpose.ifEmpty { null },
                "needs" to node.needs.map { it.name },
                "skips" to node.skips.map { (rule, reason) -> mapOf("rule" to rule.name, "reason" to reason) },
                "go" to node.transitions.map(::transition),
            )

    private fun kind(kind: NodeKind): String =
        when (kind) {
            NodeKind.Start -> "START"
            is NodeKind.Screen -> "SCREEN"
            is NodeKind.State -> "STATE"
            NodeKind.Decision -> "DECISION"
            NodeKind.Process -> "PROCESS"
            NodeKind.External -> "EXTERNAL"
            NodeKind.End -> "END"
        }

    private fun details(kind: NodeKind): Map<String, Any> =
        when (kind) {
            is NodeKind.Screen -> compact("content" to kind.content.name, "frame" to kind.frame?.name)
            is NodeKind.State -> compact("screen" to kind.screen.value, "state" to kind.kind.name)
            else -> emptyMap()
        }

    private fun transition(transition: Transition): Map<String, Any> =
        compact(
            "id" to transition.id.value,
            "to" to transition.to.value,
            "by" to transition.trigger.name,
            "label" to transition.label.ifEmpty { null },
            "on" to transition.branch.outcome.name,
            "if" to transition.branch.condition,
            "open" to transition.opening.name,
        )

    // 화면이 없어진 상태처럼 그릴 수 없는 본문은 뺀다. 그 까닭은 violations에 있다.
    private fun body(
        flow: Flow,
        node: NodeId,
    ): Pair<String, Map<String, Any>>? {
        val body = flow.drawn(node) ?: return null
        val amounts = flow.amounts(node) ?: return null
        return node.value to mapOf("elements" to body.elements.map(::element), "parts" to amounts.parts, "pieces" to amounts.pieces)
    }

    private fun element(element: Element): Map<String, Any> =
        compact("el" to element.id.value) +
            when (element) {
                is PartUse -> partUse(element)
                is Exemption -> mapOf("exception" to exemption(element))
            } + compact("go" to element.transitions.map { it.value }, "hidden" to !element.visible)

    private fun partUse(use: PartUse): Map<String, Any> =
        compact(
            "part" to use.part.value,
            "state" to
                use.display.state
                    .takeIf { it != PartState.DEFAULT }
                    ?.name,
            "inputs" to use.inputs.mapValues { input(it.value) },
            "slots" to use.slots.mapValues { (_, children) -> children.map(::element) },
            "stay" to use.connection.reasonForNone,
            "repeat" to use.display.repeated,
        )

    private fun exemption(exemption: Exemption): Map<String, Any> =
        compact(
            "reason" to exemption.reason,
            "tried" to exemption.reviewed.map { it.value },
            "pieces" to exemption.pieces.map { mapOf("kind" to it.kind.name, "content" to it.content) },
        )

    fun input(value: InputValue): Any =
        when (value) {
            is InputValue.Text -> value.value
            is InputValue.Flag -> value.on
            is InputValue.Image -> mapOf("asset" to value.asset)
        }
}
