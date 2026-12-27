package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding

/** 시작에서 출발해 끝에 닿는지 본다. 도착 노드가 없는 이동은 길로 치지 않고 따로 알린다. */
internal class PathGaps(
    private val graph: Graph,
) {
    private val nodes = graph.nodes
    private val paths = Paths(graph)

    fun find(): List<Finding> = unreachable() + stuck() + missingTargets()

    // 시작이 없으면 모든 노드가 갈 수 없는 노드가 된다. 원인 하나만 알린다. 끝이 없을 때도 같다.
    private fun unreachable(): List<Finding> {
        val starts = nodes.filter { it.kind == NodeKind.Start }.map { it.id }
        return if (starts.isEmpty()) {
            listOf(Finding(GapRule.START_MISSING))
        } else {
            paths.unreachableFrom(starts).findings(GapRule.UNREACHABLE)
        }
    }

    private fun stuck(): List<Finding> {
        val ends = graph.ends
        return if (ends.isEmpty()) listOf(Finding(GapRule.END_MISSING)) else paths.stuckBefore(ends).findings(GapRule.NO_WAY_TO_END)
    }

    private fun missingTargets(): List<Finding> =
        nodes.flatMap { node ->
            node.transitions
                .filter { graph.node(it.to) == null }
                .map { Finding(GapRule.TARGET_MISSING, listOf(node.id.value, it.id.value), listOf(it.to.value)) }
        }
}
