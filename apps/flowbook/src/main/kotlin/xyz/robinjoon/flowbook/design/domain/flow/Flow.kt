package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.flow.graph.Graph
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.BodyReview
import xyz.robinjoon.flowbook.design.domain.flow.screen.Drawings
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.domain.AggregateRoot

@AggregateRoot
class Flow private constructor(
    val id: FlowId,
    val space: SpaceId,
    val content: FlowContent,
) {
    val graph = Graph(content.nodes.associateBy { it.id })
    private val drawings by lazy { Drawings(graph, content.bodies) }
    private val review by lazy { content.kit?.let { BodyReview(drawings, it) } }

    /** 화면을 그리기 전에 채워야 하는 조건. */
    val gaps: List<Finding> by lazy { (graph.gaps() + kitGaps()).snapshot() }

    /** 화면 단계에서 완성까지 남은 일. */
    val remaining: List<Finding> by lazy {
        graph.nodes
            .filter { it.kind.drawable }
            .flatMap(::unfinished)
            .snapshot()
    }

    val warnings: List<Finding> get() = review?.warnings.orEmpty()

    val stage: Stage
        get() =
            when {
                gaps.isNotEmpty() -> Stage.DESIGN
                remaining.isNotEmpty() -> Stage.SCREENS
                else -> Stage.COMPLETE
            }

    /** 실제로 그릴 본문. 상태면 주인 화면에 다른 점을 적용한 결과다. */
    fun drawn(node: NodeId): ScreenBody? = drawings.of(node)?.body

    /** 모두 적용한 결과로 판정한다. 하나라도 거절되면 이 흐름을 그대로 쓴다. */
    fun change(changes: List<FlowChange>): Verdict<Flow> {
        val draft = FlowDraft(content)
        changes.forEach(draft::apply)
        val next = Flow(id, space, draft.content)
        val catalog = next.content.kit
        require(catalog == null || catalog.space == space) { "The part catalog belongs to another space." }
        val findings = (draft.findings + next.graph.errors()).ifEmpty { next.bodyFindings() }
        return if (findings.isEmpty()) Verdict.Accepted(next, next.warnings) else Verdict.Rejected(findings)
    }

    // 본문은 설계를 마친 흐름에만 있을 수 있다. 본문을 처음 저장할 때와 설계를 되돌릴 때 모두 이 조건에 걸린다.
    private fun bodyFindings(): List<Finding> = if (content.bodies.isEmpty()) emptyList() else gaps + review?.violations.orEmpty()

    private fun kitGaps(): List<Finding> {
        val catalog = content.kit ?: return listOf(Finding(StageRule.KIT_MISSING))
        return graph.nodes.flatMap { node -> missingRoles(node, catalog) }
    }

    private fun missingRoles(
        node: Node,
        catalog: PartCatalog,
    ): List<Finding> {
        val missing = node.needs.filterNot(catalog::has)
        return if (missing.isEmpty()) {
            emptyList()
        } else {
            listOf(
                Finding(StageRule.ROLE_MISSING, listOf(node.id.value), missing.map { it.name }),
            )
        }
    }

    private fun unfinished(node: Node): List<Finding> {
        val drawing = drawings.of(node.id) ?: return listOf(Finding(StageRule.BODY_MISSING, listOf(node.id.value)))
        return node.transitions
            .filter { it.trigger == Trigger.USER && !drawing.connects(it) }
            .map { Finding(StageRule.TRANSITION_NOT_CONNECTED, listOf(node.id.value, it.id.value)) }
    }

    companion object {
        fun start(
            id: FlowId,
            space: SpaceId,
        ): Flow = Flow(id, space, FlowContent())

        /** 저장된 내용도 새 변경과 같은 규칙으로 검사한다. */
        fun restore(
            id: FlowId,
            space: SpaceId,
            content: FlowContent,
        ): Flow {
            val changes =
                listOfNotNull(content.kit?.let(FlowChange::UseKit)) +
                    content.nodes.map(FlowChange::AddNode) +
                    content.bodies.map { (node, body) -> FlowChange.DrawBody(node, body) }
            return when (val verdict = start(id, space).change(changes)) {
                is Verdict.Accepted -> verdict.value

                is Verdict.Rejected -> throw IllegalArgumentException(
                    "Stored flow $id breaks ${verdict.findings.map { it.rule.name }.distinct()}.",
                )
            }
        }
    }
}
