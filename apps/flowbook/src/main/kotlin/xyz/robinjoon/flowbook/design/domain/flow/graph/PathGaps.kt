package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding

/** 시작에서 출발해 끝에 닿는지 본다. 도착 노드가 없는 이동은 길로 치지 않고 따로 알린다. */
internal class PathGaps(
    private val graph: Graph,
) {
    private val nodes = graph.nodes
    private val steps =
        nodes.flatMap { node ->
            node.transitions.filter { graph.node(it.to) != null }.map { node.id to it.to }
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

    private fun missingTargets(): List<Finding> =
        nodes.flatMap { node ->
            node.transitions
                .filter { graph.node(it.to) == null }
                .map { Finding(GapRule.TARGET_MISSING, listOf(node.id.value, it.id.value), listOf(it.to.value)) }
        }
}
