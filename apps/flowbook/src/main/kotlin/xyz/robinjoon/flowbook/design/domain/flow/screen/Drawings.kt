package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.adapter.outbound.look.flattened
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.flow.graph.Graph
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger

/** 예외 비율이 센 보이는 부품과 직접 그린 조각의 수. */
data class Amounts(
    val parts: Int,
    val pieces: Int,
)

/** 화면이나 상태 하나를 실제로 그릴 모습. [screen]은 상태면 주인 화면, 화면이면 자신이다. */
internal class Drawing(
    val node: Node,
    val screen: Node,
    val body: ScreenBody,
    private val look: List<SeenElement>,
) {
    val elements = body.placed()

    /** 사용자에게 보이는 내용이 있는 요소만 자식까지 펼친 목록. */
    val seen = look.flatMap(SeenElement::flattened)

    /** 상태를 보는 동안에도 주인 화면의 이동을 쓸 수 있다. */
    val usable: Map<TransitionId, Transition> = (screen.transitions + node.transitions).associateBy { it.id }

    /** 보이는 요소를 눌러 일으킬 수 있는 이동. */
    val pressable: List<Transition> =
        seen
            .filter { it.element.pressable }
            .flatMap { it.element.transitions }
            .distinct()
            .mapNotNull(usable::get)
            .filter { it.trigger == Trigger.USER }

    // 배치용 부품은 겹겹이 넣어도 화면에 보이는 것이 늘지 않아 부품 수에서 뺀다.
    val amounts =
        Amounts(
            parts = seen.count { it.element is PartUse && !it.layout },
            pieces = seen.sumOf { (it.element as? Exemption)?.pieces?.size ?: 0 },
        )

    fun looksLike(other: List<SeenElement>): Boolean = look.look() == other.look()

    fun looksLike(other: Drawing): Boolean = looksLike(other.look)
}

/** 저장한 본문을 노드 순서대로 그릴 모습으로 푼다. */
internal class Drawings(
    private val graph: Graph,
    private val bodies: Map<NodeId, Body>,
    catalog: PartCatalog?,
) {
    private val appearance = Appearance(catalog)
    private val problems = mutableListOf<Finding>()
    val all: List<Drawing> = graph.nodes.mapNotNull(::draw)
    val findings: List<Finding> =
        problems + bodies.keys.filter { graph.node(it) == null }.map { Finding(IdRule.UNKNOWN_ID, listOf(it.value)) }
    private val byNode = all.associateBy { it.node.id }

    fun of(node: NodeId): Drawing? = byNode[node]

    private fun draw(node: Node): Drawing? {
        val kind = node.kind
        val body = bodies[node.id]
        return when {
            body == null -> null
            kind is NodeKind.Screen && body is ScreenBody -> Drawing(node, node, body, appearance.of(body))
            kind is NodeKind.State && body is StateBody -> state(node, kind.screen, body)
            else -> null.also { problems += Finding(ScreenRule.BODY_NOT_ALLOWED, listOf(node.id.value)) }
        }
    }

    private fun state(
        node: Node,
        owner: NodeId,
        changes: StateBody,
    ): Drawing? {
        val screen = graph.node(owner)
        val base = bodies[owner] as? ScreenBody
        if (screen == null || base == null) {
            problems += Finding(ScreenRule.SCREEN_BODY_MISSING, listOf(node.id.value), listOf(owner.value))
            return null
        }
        val edited = base.edited(changes.edits)
        problems += edited.findings.map { it.at(node.id) }
        if (edited.body == null) return null
        val drawing = Drawing(node, screen, edited.body.detached(), appearance.of(edited.body))
        if (edited.findings.isEmpty() && drawing.looksLike(appearance.of(base))) {
            problems += Finding(ScreenRule.SAME_AS_SCREEN, listOf(node.id.value), listOf(owner.value))
        }
        return drawing
    }
}

internal fun Finding.at(node: NodeId): Finding = Finding(rule, listOf(node.value) + target, values)
