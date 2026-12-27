package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind

/** 두 요청이 같은 것을 건드렸는지 견주는 단위. */
sealed interface FlowTarget {
    data class OfNode(
        val id: NodeId,
    ) : FlowTarget

    data class OfBody(
        val node: NodeId,
    ) : FlowTarget

    data object OfKit : FlowTarget

    data object OfFrame : FlowTarget
}

/** [base]와 견주어 더하거나 바꾸거나 지운 대상. */
fun FlowContent.changedSince(base: FlowContent): Set<FlowTarget> {
    val before = base.nodes.associateBy { it.id }
    val after = nodes.associateBy { it.id }
    return buildSet {
        if (kit?.version != base.kit?.version) add(FlowTarget.OfKit)
        if (frame != base.frame) add(FlowTarget.OfFrame)
        (after.keys + before.keys).filter { after[it] != before[it] }.forEach { add(FlowTarget.OfNode(it)) }
        (bodies.keys + base.bodies.keys).filter { bodies[it] != base.bodies[it] }.forEach { add(FlowTarget.OfBody(it)) }
    }
}

/**
 * 이 변경들이 고치거나 참조하는 대상.
 *
 * 본문은 노드의 이동과 부품 계약을 보고 적은 것이고, 상태 본문은 주인 화면의 요소까지 가리킨다.
 */
internal fun targetsOf(
    changes: List<FlowChange>,
    current: List<Node>,
): Set<FlowTarget> {
    val nodes = (current + changes.filterIsInstance<FlowChange.PutNode>().map { it.node }).associateBy { it.id }
    return changes.flatMap { targetsOf(it, nodes) }.toSet()
}

private fun targetsOf(
    change: FlowChange,
    nodes: Map<NodeId, Node>,
): List<FlowTarget> =
    when (change) {
        is FlowChange.UseFrame -> listOf(FlowTarget.OfFrame)
        is FlowChange.UseKit -> listOf(FlowTarget.OfKit)
        is FlowChange.PutNode -> (change.node.pointed() + change.node.id).map(FlowTarget::OfNode)
        is FlowChange.RemoveNode -> listOf(FlowTarget.OfNode(change.id), FlowTarget.OfBody(change.id))
        is FlowChange.DrawBody -> drawn(change.node, nodes)
        is FlowChange.EditScreen -> drawn(change.node, nodes)
        is FlowChange.SetElement -> drawn(change.node, nodes)
        is FlowChange.EraseBody -> listOf(FlowTarget.OfBody(change.node))
    }

private fun drawn(
    node: NodeId,
    nodes: Map<NodeId, Node>,
): List<FlowTarget> =
    listOf(FlowTarget.OfKit) + listOfNotNull(node, nodes[node]?.owner()).flatMap { listOf(FlowTarget.OfNode(it), FlowTarget.OfBody(it)) }

private fun Node.owner(): NodeId? = (kind as? NodeKind.State)?.screen

/** [base]를 읽은 뒤에 새로 [removed]를 가리키게 된 노드. 모르고 지우면 그 이동이 갈 곳을 잃는다. */
internal fun FlowContent.pointingAnewAt(
    removed: Set<NodeId>,
    base: FlowContent,
): Set<FlowTarget> {
    val before = base.nodes.associateBy { it.id }
    return nodes
        .filter { node -> node.pointed().any { it in removed && it !in before[node.id]?.pointed().orEmpty() } }
        .map { FlowTarget.OfNode(it.id) }
        .toSet()
}

private fun Node.pointed(): Set<NodeId> = (transitions.map { it.to } + listOfNotNull(owner())).toSet()
