package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding

/**
 * 노드에서 노드로 이어지는 길.
 *
 * [pressed]가 있으면 사용자 이동은 그 노드의 화면에서 실제로 누를 수 있는 것만 길로 친다. 없으면 그래프에 적은 이동이 모두
 * 길이다.
 */
internal class Paths(
    private val graph: Graph,
    private val pressed: ((Node) -> List<Transition>)? = null,
) {
    private val steps = graph.nodes.flatMap(::steps)
    private val forward = steps.groupBy({ it.first }, { it.second })
    private val backward = steps.groupBy({ it.second }, { it.first })

    /** [starts]에서 갈 수 없게 끊긴 자리와, 그 자리 때문에 함께 갈 수 없는 노드 수. */
    fun unreachableFrom(starts: List<NodeId>): Map<NodeId, Int> = breaks(starts, forward)

    /** [ends]로 갈 수 없게 끊긴 자리와, 그 자리 때문에 함께 갈 수 없는 노드 수. */
    fun stuckBefore(ends: List<NodeId>): Map<NodeId, Int> = breaks(ends, backward)

    // 기다리는 상태가 아니면 화면에 있던 버튼을 그대로 쓸 수 있으므로 주인 화면의 이동도 길이다.
    // 상태마다 주인의 이동을 베끼면 이동 수가 곱으로 늘어서, 화면의 이동을 모은 자리를 하나 두고 함께 거친다.
    private fun steps(node: Node): List<Pair<NodeId, NodeId>> {
        val targets = drawnOnly(node).map { it.to }.filter { graph.node(it) != null }
        val seen = pressed?.invoke(node).orEmpty().mapNotNull { graph.node(it.to)?.id }
        return seen.map { node.id to it } +
            when (val kind = node.kind) {
                is NodeKind.Screen -> targets.map { exits(node.id) to it } + (node.id to exits(node.id))
                is NodeKind.State if !kind.waiting -> targets.map { node.id to it } + (node.id to exits(kind.screen))
                else -> targets.map { node.id to it }
            }
    }

    private fun drawnOnly(node: Node): List<Transition> =
        if (pressed == null || !node.kind.drawable) node.transitions else node.transitions.filter { it.trigger != Trigger.USER }

    // 끊긴 노드를 모두 알리면 원인이 묻힌다. 다른 끊긴 노드 때문이 아닌 자리만 남긴다. 처음 훑을 때 고른 자리도 뒤에 고른
    // 자리에서 이어질 수 있으므로 거꾸로 한 번 더 훑는다.
    private fun breaks(
        anchors: List<NodeId>,
        next: Map<NodeId, List<NodeId>>,
    ): Map<NodeId, Int> {
        val connected = anchors.toMutableSet()
        spread(anchors, next, connected)
        val seen = connected.toMutableSet()
        val candidates = graph.nodes.map { it.id }.filter { id -> seen.add(id).also { if (it) spread(listOf(id), next, seen) } }
        val covered = connected.toMutableSet()
        return candidates
            .reversed()
            .mapNotNull { id ->
                if (covered.add(id)) id to spread(listOf(id), next, covered).count { graph.node(it) != null } else null
            }.reversed()
            .toMap()
    }

    // 재귀로 따라가면 깊은 흐름에서 스택이 넘친다.
    private fun spread(
        from: List<NodeId>,
        next: Map<NodeId, List<NodeId>>,
        seen: MutableSet<NodeId>,
    ): List<NodeId> {
        val found = mutableListOf<NodeId>()
        val waiting = ArrayDeque(from)
        while (waiting.isNotEmpty()) {
            val added = next[waiting.removeFirst()].orEmpty().filter(seen::add)
            found += added
            waiting += added
        }
        return found
    }

    // 노드 ID에 쓸 수 없는 문자를 넣어 실제 노드와 겹치지 않게 한다.
    private fun exits(screen: NodeId) = NodeId("$screen/exits")
}

/** 끊긴 자리를 [rule]로 알린다. 값은 함께 끊긴 노드 수다. */
internal fun Map<NodeId, Int>.findings(rule: GapRule): List<Finding> =
    map { (node, behind) -> Finding(rule, listOf(node.value), if (behind == 0) emptyList() else listOf("$behind")) }
