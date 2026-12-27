package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.Answer
import xyz.robinjoon.flowbook.design.application.model.BodyText
import xyz.robinjoon.flowbook.design.application.model.ElementFilter
import xyz.robinjoon.flowbook.design.application.model.ElementPlace
import xyz.robinjoon.flowbook.design.application.model.ElementRow
import xyz.robinjoon.flowbook.design.application.model.FlowStatus
import xyz.robinjoon.flowbook.design.application.model.Question
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.PieceKind

/** 흐름 하나만 보고 답할 수 있는 질문들. */
internal class FlowAnswers(
    private val flow: Flow,
) {
    private val catalog = flow.content.kit

    fun status(openThreads: Int): Answer =
        Answer.OfStatus(FlowStatus(flow.stage, catalog?.version, flow.content.frame, flow.left, openThreads))

    fun graph(around: NodeId?): Answer {
        if (around == null) return Answer.OfGraph(flow.graph.nodes)
        val center = flow.graph.node(around) ?: return Answer.Missing("node")
        val leaving = center.transitions.map { it.to }.toSet()
        return Answer.OfGraph(
            flow.graph.nodes.filter { node ->
                node == center || node.id in leaving ||
                    node.transitions.any { it.to == around }
            },
        )
    }

    fun screen(question: Question.ScreenText): Answer {
        val writer = MarkupWriter(catalog)
        val body =
            flow.content.bodies[question.node] ?: return Answer.Missing(if (flow.graph.node(question.node) == null) "node" else "body")
        if (question.element == null) return Answer.OfBody(writer.write(body))
        val element = drawn(question.node).firstOrNull { it.id == question.element } ?: return Answer.Missing("el")
        return Answer.OfBody(BodyText.Screen(writer.write(listOf(element))))
    }

    fun rows(node: NodeId): Answer = flow.seen(node)?.let { seen -> Answer.OfRows(seen.map(::row)) } ?: Answer.Missing("body")

    /** 상태에서는 화면과 달라진 요소만 찾는다. 물려받은 요소까지 찾으면 상태마다 같은 요소가 되풀이된다. */
    fun search(filter: ElementFilter): Answer =
        Answer.OfSearch(
            flow.graph.nodes.flatMap { node ->
                val inherited = (node.kind as? NodeKind.State)?.let { drawn(it.screen).toSet() }.orEmpty()
                drawn(node.id).filter { it !in inherited && matches(it, filter) }.map { ElementPlace(node.id, it.id) }
            },
        )

    private fun drawn(node: NodeId): List<Element> = flow.drawn(node)?.placed().orEmpty()

    private fun matches(
        element: Element,
        filter: ElementFilter,
    ): Boolean {
        val part = (element as? PartUse)?.part
        return (filter.text == null || text(element).contains(filter.text, ignoreCase = true)) &&
            (filter.part == null || filter.part == partName(element)) &&
            (filter.role == null || part?.let { catalog?.part(it) }?.role == filter.role) &&
            (filter.transition == null || filter.transition in element.transitions)
    }

    private fun row(element: Element) = ElementRow(element.id, partName(element), text(element), element.transitions)

    private fun partName(element: Element): String = if (element is PartUse) element.part.value else MarkupReader.EXCEPTION

    private fun text(element: Element): String =
        when (element) {
            is PartUse -> texts(element)
            is Exemption -> element.pieces.filter { it.kind == PieceKind.TEXT }.map { it.content }
        }.joinToString(" / ")

    // 선택지도 글자로 저장하지만 화면에 나오는 글자가 아니다. 적지 않은 값은 기본값이 보인다.
    private fun texts(use: PartUse): List<String> =
        catalog
            ?.part(use.part)
            ?.inputs
            .orEmpty()
            .filter { it.type == InputType.Text }
            .mapNotNull { (use.inputs[it.name] ?: it.default) as? InputValue.Text }
            .filterNot { it.blank }
            .map { it.value }
}
