package xyz.robinjoon.flowbook.design.domain.flow.graph

/** 시트나 팝업으로 열리는 화면. 상태로 바로 들어가도 그 상태의 화면이 열린 것이다. */
internal class Overlays(
    private val graph: Graph,
) {
    private val openings =
        graph.nodes.flatMap { node ->
            node.transitions
                .filter { it.opening == Opening.SHEET || it.opening == Opening.POPUP }
                .mapNotNull { graph.node(it.to) }
                .map { node to it }
        }

    val screens: Set<NodeId> = (openings.mapNotNull { (_, target) -> graph.screenOf(target) } + afterDecisions()).toSet()

    // 열지 말지 판단한 뒤에 도착한 화면도 열린 것이다. 열지 않기로 해서 원래 화면으로 돌아온 갈래는 뺀다.
    private fun afterDecisions(): List<NodeId> =
        openings
            .filter { (_, target) -> target.kind == NodeKind.Decision }
            .groupBy({ (_, target) -> target }, { (source, _) -> graph.screenOf(source) })
            .flatMap { (decision, sources) -> beyond(decision).filter { screen -> sources.any { it != screen } } }

    private fun beyond(decision: Node): Set<NodeId> {
        val seen = mutableSetOf(decision.id)
        val waiting = ArrayDeque(listOf(decision))
        val reached = mutableSetOf<NodeId>()
        while (waiting.isNotEmpty()) {
            val next =
                waiting
                    .removeFirst()
                    .transitions
                    .filter { it.opening != Opening.CLOSE }
                    .mapNotNull { graph.node(it.to) }
            reached += next.mapNotNull(graph::screenOf)
            waiting += next.filter { it.kind == NodeKind.Decision && seen.add(it.id) }
        }
        return reached
    }
}
