package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding

/** 시작에서 출발해 끝에 닿는지 본다. 도착 노드가 없는 이동은 길로 치지 않고 따로 알린다. */
internal class PathGaps(
    private val graph: Graph,
) {
    private val nodes = graph.nodes

    // 기다리는 상태가 아니면 화면에 있던 버튼을 그대로 쓸 수 있으므로 주인 화면의 이동도 길이다.
    // 상태마다 주인의 이동을 베끼면 이동 수가 곱으로 늘어서, 화면의 이동을 모은 자리를 하나 두고 함께 거친다.
    private val steps =
        nodes.flatMap { node ->
            val targets = node.transitions.map { it.to }.filter { graph.node(it) != null }
            when (val kind = node.kind) {
                is NodeKind.Screen -> targets.map { exits(node.id) to it } + (node.id to exits(node.id))
                is NodeKind.State if !kind.waiting -> targets.map { node.id to it } + (node.id to exits(kind.screen))
                else -> targets.map { node.id to it }
            }
        }

    fun find(): List<Finding> = unreachable() + stuck() + missingTargets()

    // 시작이 없으면 모든 노드가 갈 수 없는 노드가 된다. 원인 하나만 알린다. 끝이 없을 때도 같다.
    private fun unreachable(): List<Finding> {
        val starts = nodes.filter { it.kind == NodeKind.Start }.map { it.id }
        if (starts.isEmpty()) return listOf(Finding(GapRule.START_MISSING))
        return outside(connected(starts, steps.groupBy({ it.first }, { it.second })), GapRule.UNREACHABLE)
    }

    private fun stuck(): List<Finding> {
        val ends = nodes.filter { it.kind == NodeKind.End }.map { it.id }
        if (ends.isEmpty()) return listOf(Finding(GapRule.END_MISSING))
        return outside(connected(ends, steps.groupBy({ it.second }, { it.first })), GapRule.NO_WAY_TO_END)
    }

    private fun outside(
        connected: Set<NodeId>,
        rule: GapRule,
    ): List<Finding> = nodes.filter { it.id !in connected }.map { Finding(rule, listOf(it.id.value)) }

    // 재귀로 따라가면 깊은 흐름에서 스택이 넘친다.
    private fun connected(
        from: List<NodeId>,
        next: Map<NodeId, List<NodeId>>,
    ): Set<NodeId> {
        val seen = from.toMutableSet()
        val waiting = ArrayDeque(from)
        while (waiting.isNotEmpty()) {
            waiting += next[waiting.removeFirst()].orEmpty().filter(seen::add)
        }
        return seen
    }

    // 노드 ID에 쓸 수 없는 문자를 넣어 실제 노드와 겹치지 않게 한다.
    private fun exits(screen: NodeId) = NodeId("$screen/exits")

    private fun missingTargets(): List<Finding> =
        nodes.flatMap { node ->
            node.transitions
                .filter { graph.node(it.to) == null }
                .map { Finding(GapRule.TARGET_MISSING, listOf(node.id.value, it.id.value), listOf(it.to.value)) }
        }
}
