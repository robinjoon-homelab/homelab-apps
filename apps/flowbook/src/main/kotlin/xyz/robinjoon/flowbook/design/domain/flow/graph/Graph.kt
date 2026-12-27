package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.duplicateIds
import xyz.robinjoon.flowbook.design.domain.invalidIds
import xyz.robinjoon.flowbook.design.domain.snapshot

/** 노드 ID가 겹치지 않는 그래프. */
class Graph internal constructor(
    private val byId: Map<NodeId, Node>,
) {
    val nodes: List<Node> = byId.values.snapshot()

    fun node(id: NodeId): Node? = byId[id]

    /** 상태는 주인 화면을, 화면은 자신을 돌려준다. */
    fun screenOf(node: Node): NodeId? =
        when (val kind = node.kind) {
            is NodeKind.State -> kind.screen
            is NodeKind.Screen -> node.id
            else -> null
        }

    /** 저장을 항상 거절하는 오류. */
    internal fun errors(): List<Finding> {
        val transitions = nodes.flatMap { node -> node.transitions.map { listOf(node.id.value, it.id.value) } }
        return invalidIds(nodes.map { listOf(it.id.value) } + transitions) +
            duplicateIds(transitions) +
            nodes.mapNotNull(::kindError)
    }

    private fun kindError(node: Node): Finding? {
        val kind = node.kind
        return when {
            kind is NodeKind.State && byId[kind.screen]?.kind !is NodeKind.Screen -> {
                Finding(StructureRule.STATE_WITHOUT_SCREEN, listOf(node.id.value), listOf(kind.screen.value))
            }

            kind == NodeKind.End && node.transitions.isNotEmpty() -> {
                Finding(StructureRule.TRANSITION_FROM_END, listOf(node.id.value), node.transitions.map { it.id.value })
            }

            else -> {
                null
            }
        }
    }

    /** 화면을 그리기 전에 채워야 하는 빈틈. 노드와 이동 수에 비례하는 시간에 끝난다. */
    fun gaps(): List<Finding> = PathGaps(this).find() + NodeGaps(this).find()
}
