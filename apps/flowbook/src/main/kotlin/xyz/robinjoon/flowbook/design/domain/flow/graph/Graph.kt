package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.LimitRule
import xyz.robinjoon.flowbook.design.domain.MAX_NAME
import xyz.robinjoon.flowbook.design.domain.MAX_NOTE
import xyz.robinjoon.flowbook.design.domain.duplicateIds
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import xyz.robinjoon.flowbook.design.domain.invalidIds
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.design.domain.tooLong

/** 노드 ID가 겹치지 않는 그래프. */
class Graph internal constructor(
    private val byId: Map<NodeId, Node>,
) {
    val nodes: List<Node> = byId.values.snapshot()

    val ends: List<NodeId> get() = nodes.filter { it.kind == NodeKind.End }.map { it.id }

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
        if (nodes.size > MAX_NODES) return listOf(Finding(LimitRule.TOO_MANY_NODES, values = listOf("$MAX_NODES")))
        val transitions = nodes.flatMap { node -> node.transitions.map { listOf(node.id.value, it.id.value) } }
        return invalidIds(nodes.map { listOf(it.id.value) } + transitions) +
            duplicateIds(transitions) +
            nodes.mapNotNull(::kindError) +
            nodes.flatMap(::textErrors)
    }

    private fun textErrors(node: Node): List<Finding> {
        val id = node.id.value
        return listOfNotNull(
            Finding(StructureRule.NAME_MISSING, listOf(id)).takeUnless { node.description.name.hasVisibleText() },
            tooLong(listOf(id, "name"), node.description.name, MAX_NAME),
            tooLong(listOf(id, "purpose"), node.description.purpose, MAX_NOTE),
        ) + node.skips.mapNotNull { (rule, reason) -> tooLong(listOf(id, rule.name), reason, MAX_NOTE) } +
            node.transitions.flatMap {
                listOfNotNull(
                    tooLong(listOf(id, it.id.value, "label"), it.label, MAX_NAME),
                    tooLong(listOf(id, it.id.value, "when"), it.branch.condition, MAX_NOTE),
                )
            }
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

    private companion object {
        const val MAX_NODES = 500
    }
}
