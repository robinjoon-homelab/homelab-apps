package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Finding

/** 노드 종류마다 있어야 할 갈래와 상태를 본다. */
internal class NodeGaps(
    private val graph: Graph,
) {
    private val states =
        graph.nodes
            .mapNotNull { it.kind as? NodeKind.State }
            .groupBy({ it.screen }, { it.kind })
            .mapValues { it.value.toSet() }

    private val overlays = Overlays(graph).screens

    fun find(): List<Finding> = graph.nodes.flatMap { node -> missing(node) + userTransitions(node) }

    private fun missing(node: Node): List<Finding> {
        val rules =
            when (val kind = node.kind) {
                NodeKind.Decision -> decision(node)
                NodeKind.Process -> process(node)
                is NodeKind.Screen -> screen(node, kind.content)
                else -> emptyList()
            }
        return rules.filterNot(node::skipped).map { Finding(it, listOf(node.id.value)) }
    }

    private fun decision(node: Node): List<GapRule> =
        listOfNotNull(
            GapRule.TOO_FEW_BRANCHES.takeIf { node.transitions.size < 2 || node.count(Outcome.OTHERWISE) == node.transitions.size },
            GapRule.OTHERWISE_MISSING.takeUnless { node.leadsTo(Outcome.OTHERWISE) },
            GapRule.OTHERWISE_REPEATED.takeIf { node.count(Outcome.OTHERWISE) > 1 },
        )

    private fun process(node: Node): List<GapRule> =
        listOfNotNull(
            GapRule.SUCCESS_MISSING.takeUnless { node.leadsTo(Outcome.SUCCESS) },
            GapRule.FAILURE_MISSING.takeUnless { node.leadsTo(Outcome.FAILURE) },
        )

    private fun screen(
        node: Node,
        content: ScreenContent,
    ): List<GapRule> {
        val present = states[node.id].orEmpty()
        val closes = node.transitions.any { it.opening == Opening.CLOSE && it.trigger == Trigger.USER }
        return requiredStates.getValue(content).filterKeys { it !in present }.values +
            listOfNotNull(GapRule.CLOSE_MISSING.takeIf { node.id in overlays && !closes })
    }

    // 화면이 없는 노드에는 누를 요소를 둘 수 없다. 화면을 다 그린 뒤에 막히지 않게 설계에서 알린다.
    private fun userTransitions(node: Node): List<Finding> {
        if (node.kind.drawable) return emptyList()
        return node.transitions
            .filter { it.trigger == Trigger.USER }
            .map { Finding(GapRule.USER_TRANSITION_WITHOUT_SCREEN, listOf(node.id.value, it.id.value)) }
    }

    private companion object {
        val requiredStates =
            mapOf(
                ScreenContent.LIST to
                    mapOf(
                        StateKind.LOADING to GapRule.LOADING_STATE_MISSING,
                        StateKind.EMPTY to GapRule.EMPTY_STATE_MISSING,
                        StateKind.FAILED to GapRule.FAILED_STATE_MISSING,
                    ),
                ScreenContent.DETAIL to
                    mapOf(
                        StateKind.LOADING to GapRule.LOADING_STATE_MISSING,
                        StateKind.FAILED to GapRule.FAILED_STATE_MISSING,
                    ),
                ScreenContent.FORM to
                    mapOf(
                        StateKind.INPUT_ERROR to GapRule.INPUT_ERROR_STATE_MISSING,
                        StateKind.SUBMITTING to GapRule.SUBMITTING_STATE_MISSING,
                        StateKind.SUBMIT_FAILED to GapRule.SUBMIT_FAILED_STATE_MISSING,
                    ),
                ScreenContent.NONE to emptyMap(),
            )
    }
}
