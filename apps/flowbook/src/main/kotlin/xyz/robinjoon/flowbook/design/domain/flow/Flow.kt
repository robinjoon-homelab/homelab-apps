package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Graph
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Paths
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.graph.findings
import xyz.robinjoon.flowbook.design.domain.flow.screen.Amounts
import xyz.robinjoon.flowbook.design.domain.flow.screen.BodyReview
import xyz.robinjoon.flowbook.design.domain.flow.screen.Drawing
import xyz.robinjoon.flowbook.design.domain.flow.screen.Drawings
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.snapshot
import xyz.robinjoon.flowbook.domain.AggregateRoot
import java.time.Instant

/** 저장한 흐름을 되살릴 때 쓰는 값. */
data class FlowSnapshot(
    val id: FlowId,
    val space: SpaceId,
    val label: FlowLabel,
    val content: FlowContent,
    val version: Int,
    val trashedAt: Instant? = null,
)

/** [version]은 [content]가 바뀔 때만 늘어난다. 제목과 경로, 휴지통은 버전을 만들지 않는다. */
@AggregateRoot
class Flow private constructor(
    val id: FlowId,
    val space: SpaceId,
    val label: FlowLabel,
    val content: FlowContent,
    val version: Int,
    val trashedAt: Instant?,
) {
    val graph = Graph(content.nodes.associateBy { it.id })
    private val drawings by lazy { Drawings(graph, content.bodies, content.kit) }
    private val review by lazy { content.kit?.let { BodyReview(drawings, it) } }

    /** 화면을 그리기 전에 채워야 하는 조건. */
    val gaps: List<Finding> by lazy { (graph.gaps() + kitGaps()).snapshot() }

    /** 화면 단계에서 완성까지 남은 일. */
    val remaining: List<Finding> by lazy {
        graph.nodes
            .filter { it.kind.drawable }
            .flatMap(::unfinished)
            .ifEmpty(::trapped)
            .snapshot()
    }

    /** 지금 규칙으로는 저장할 수 없는 점. 저장한 뒤에 규칙이 바뀌었을 때만 생긴다. */
    val violations: List<Finding> by lazy { (graph.errors() + review?.violations.orEmpty()).snapshot() }

    /** 지금 단계를 끝내려면 고치거나 채워야 하는 것. */
    val left: List<Finding> get() = gaps + violations + if (gaps.isEmpty()) remaining else emptyList()

    val warnings: List<Finding> get() = review?.warnings.orEmpty()

    val stage: Stage
        get() =
            when {
                gaps.isNotEmpty() -> Stage.DESIGN
                violations.isNotEmpty() || remaining.isNotEmpty() -> Stage.SCREENS
                else -> Stage.COMPLETE
            }

    /** 실제로 그릴 본문. 상태면 주인 화면에 다른 점을 적용한 결과다. */
    fun drawn(node: NodeId): ScreenBody? = drawings.of(node)?.body

    /** 예외 비율을 볼 때 센 수. */
    fun amounts(node: NodeId): Amounts? = drawings.of(node)?.amounts

    /** 사용자에게 보이는 내용이 있는 요소만 자식까지 펼친 목록. */
    fun seen(node: NodeId): List<Element>? = drawings.of(node)?.seen?.map { it.element }

    /** 모두 적용한 결과로 판정한다. 하나라도 거절되면 이 흐름을 그대로 쓴다. */
    fun change(changes: List<FlowChange>): Verdict<Flow> {
        val draft = FlowDraft(content)
        changes.forEach(draft::apply)
        return judged(draft.content, draft.findings)
    }

    /** [base]를 읽고 만든 변경이, 그 뒤에 다른 요청이 바꾼 대상과 겹치는 곳. 비어 있으면 지금 내용에 그대로 적용해도 된다. */
    fun overlaps(
        changes: List<FlowChange>,
        base: FlowContent,
    ): Set<FlowTarget> {
        val removed = changes.filterIsInstance<FlowChange.RemoveNode>().map { it.id }.toSet()
        return (targetsOf(changes, content.nodes) intersect content.changedSince(base)) + content.pointingAnewAt(removed, base)
    }

    /** 화면 본문이 [before]와 달라지면서 함께 달라 보이게 된 상태. 직접 고친 상태는 넣지 않는다. */
    fun restyledSince(before: Flow): List<NodeId> =
        graph.nodes
            .filter { node ->
                graph.screenOf(node)?.let { it != node.id && inheritedChange(it, node.id, before) } == true
            }.map { it.id }

    private fun inheritedChange(
        screen: NodeId,
        state: NodeId,
        before: Flow,
    ): Boolean {
        val unchanged = state in content.bodies && content.bodies[state] == before.content.bodies[state]
        if (!unchanged || content.bodies[screen] == before.content.bodies[screen]) return false
        val earlier = before.drawings.of(state) ?: return true
        return drawings.of(state)?.looksLike(earlier) == false
    }

    /** 이전 내용으로 되돌린다. 지금 규칙을 어기는 내용이면 새로 쓸 때처럼 거절한다. */
    fun revert(earlier: FlowContent): Verdict<Flow> = judged(earlier.detached(), emptyList())

    /** 이전 [version]의 모습을 지금 이름으로 본다. 견주거나 보여 줄 때만 쓰고 저장하지 않는다. */
    fun asOf(
        version: Int,
        content: FlowContent,
    ): Flow = restore(FlowSnapshot(id, space, label, content, version, trashedAt))

    fun relabel(label: FlowLabel): Flow = Flow(id, space, label, content, version, trashedAt)

    /** 이미 휴지통에 있으면 처음 버린 시각을 지킨다. */
    fun trash(now: Instant): Flow = Flow(id, space, label, content, version, trashedAt ?: now)

    fun untrash(): Flow = Flow(id, space, label, content, version, null)

    private fun judged(
        next: FlowContent,
        problems: List<Finding>,
    ): Verdict<Flow> {
        require(next.kit == null || next.kit.space == space) { "The part catalog belongs to another space." }
        val flow = Flow(id, space, label, next, version + 1, trashedAt)
        val findings = (problems + flow.graph.errors()).ifEmpty { flow.bodyFindings() }
        return if (findings.isEmpty()) Verdict.Accepted(flow, flow.warnings) else Verdict.Rejected(findings)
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
        val unconnected =
            node.transitions
                .filter { it.trigger == Trigger.USER && it !in drawing.pressable }
                .map { Finding(StageRule.TRANSITION_NOT_CONNECTED, listOf(node.id.value, it.id.value)) }
        return unconnected.ifEmpty {
            listOfNotNull(
                Finding(GapRule.USER_ACTION_MISSING, listOf(node.id.value)).takeIf { idle(node, drawing) },
            )
        }
    }

    // 사용자가 할 수 있는 일이 하나도 보이지 않으면 그 화면에 갇힌다. 저절로 끝나는 상태는 그래프에서 이미 확인했다.
    private fun idle(
        node: Node,
        drawing: Drawing,
    ): Boolean = !node.kind.waiting && drawing.pressable.isEmpty() && !node.skipped(GapRule.USER_ACTION_MISSING)

    // 이동을 모두 연결했어도 상태가 화면의 버튼을 숨기거나 막으면 거기서 나갈 수 없다. 막힌 채 두기로 한 화면은 그래프만 본다.
    private fun trapped(): List<Finding> =
        Paths(graph) { node -> if (node.skipped(GapRule.USER_ACTION_MISSING)) reachable(node) else pressable(node) }
            .stuckBefore(graph.ends)
            .findings(GapRule.NO_WAY_TO_END)

    private fun pressable(node: Node): List<Transition> {
        val pressable = drawings.of(node.id)?.pressable.orEmpty()
        return if (node.kind.waiting) pressable.filter { it in node.transitions } else pressable
    }

    private fun reachable(node: Node): List<Transition> =
        node.transitions +
            graph
                .screenOf(node)
                ?.takeUnless { node.kind.waiting }
                ?.let(graph::node)
                ?.transitions
                .orEmpty()

    companion object {
        fun start(
            id: FlowId,
            space: SpaceId,
            label: FlowLabel,
        ): Flow = Flow(id, space, label, FlowContent(), 0, null)

        /**
         * 규칙을 어긴 흐름도 되살린다. 읽지 못하면 고칠 수도 없으므로 어긴 점은 [violations]로 알린다.
         * 노드를 구별할 수 없거나 붙을 곳이 없는 본문만 깨진 저장으로 보고 거절한다.
         */
        fun restore(stored: FlowSnapshot): Flow {
            val content = stored.content.detached()
            val ids = content.nodes.map { it.id }.toSet()
            require(ids.size == content.nodes.size) { "Stored flow ${stored.id} repeats a node." }
            require(ids.containsAll(content.bodies.keys)) { "Stored flow ${stored.id} has a body without a node." }
            return Flow(stored.id, stored.space, stored.label, content, stored.version, stored.trashedAt)
        }
    }
}
