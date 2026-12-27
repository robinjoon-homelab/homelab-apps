package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.MAX_NOTE
import xyz.robinjoon.flowbook.design.domain.MAX_TEXT
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.duplicateIds
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.hasVisibleText
import xyz.robinjoon.flowbook.design.domain.invalidIds
import xyz.robinjoon.flowbook.design.domain.tooLong

/** 요소가 부품 계약과 그래프에 맞는지 본다. 상태에서 다시 보일 수 있으므로 숨긴 요소도 검사한다. */
internal class ElementCheck(
    private val catalog: PartCatalog,
    private val usable: Map<TransitionId, Transition>,
) {
    fun findings(elements: List<Element>): List<Finding> {
        val ids = elements.map { listOf(it.id.value) }
        return invalidIds(ids) + duplicateIds(ids) + elements.flatMap(::element)
    }

    private fun element(element: Element): List<Finding> =
        foreignTransitions(element) + tooLong(element) +
            when (element) {
                is PartUse -> partUse(element)
                is Exemption -> exemption(element)
            }

    private fun foreignTransitions(element: Element): List<Finding> {
        val foreign = element.transitions.filter { it !in usable }
        return if (foreign.isEmpty()) emptyList() else listOf(element.finding(ScreenRule.FOREIGN_TRANSITION, foreign.map { it.value }))
    }

    private fun tooLong(element: Element): List<Finding> {
        val id = element.id.value
        return when (element) {
            is PartUse -> {
                element.inputs.mapNotNull { (name, value) -> tooLong(listOf(id, name), (value as? InputValue.Text)?.value, MAX_TEXT) } +
                    listOfNotNull(tooLong(listOf(id, "stay"), element.connection.reasonForNone, MAX_NOTE))
            }

            is Exemption -> {
                element.pieces.filter { it.kind == PieceKind.TEXT }.mapNotNull { tooLong(listOf(id, "text"), it.content, MAX_TEXT) } +
                    listOfNotNull(tooLong(listOf(id, "reason"), element.reason, MAX_NOTE))
            }
        }
    }

    private fun partUse(use: PartUse): List<Finding> {
        val spec = catalog.part(use.part) ?: return listOf(use.finding(ScreenRule.UNKNOWN_PART, listOf(use.part.value)))
        val unconnected = spec.role.interactive && !pressable(use) && use.connection.reasonForNone?.hasVisibleText() != true
        return use.inputs.mapNotNull { (name, value) -> given(use, spec, name to value) } +
            spec.inputs.filter { it.missingIn(use.inputs[it.name]) }.map { missing(use, it) } +
            use.slots.flatMap { (name, children) -> slot(use, spec.slot(name), name to children) } +
            listOfNotNull(
                use.finding(ScreenRule.STATE_NOT_SUPPORTED, spec.states.map { it.name }).takeUnless { spec.supports(use.display.state) },
                use.finding(ScreenRule.CONNECTION_MISSING).takeIf { unconnected },
            )
    }

    // 시스템이 일으키는 이동만 달면 눌러도 아무 일이 없다. 모르는 이동은 따로 거절하므로 여기서는 넘어간다.
    private fun pressable(use: PartUse): Boolean =
        use.transitions.any { usable[it]?.let { found -> found.trigger == Trigger.USER } ?: true }

    private fun given(
        use: PartUse,
        spec: PartSpec,
        given: Pair<String, InputValue>,
    ): Finding? {
        val (name, value) = given
        val target = listOf(use.id.value, name)
        val input = spec.input(name) ?: return Finding(ScreenRule.UNKNOWN_INPUT, target, spec.inputs.map { it.name })
        return if (input.type.accepts(value)) null else Finding(ScreenRule.INPUT_MISMATCH, target, input.type.expected())
    }

    private fun missing(
        use: PartUse,
        input: Input,
    ) = Finding(ScreenRule.INPUT_MISSING, listOf(use.id.value, input.name), input.type.expected())

    private fun slot(
        use: PartUse,
        slot: Slot?,
        filled: Pair<String, List<Element>>,
    ): List<Finding> {
        val (name, children) = filled
        if (slot == null) return listOf(Finding(ScreenRule.UNKNOWN_SLOT, listOf(use.id.value, name)))
        return children
            .filterIsInstance<PartUse>()
            .filter { child -> catalog.part(child.part)?.let { it.role !in slot.accepts } == true }
            .map { it.finding(ScreenRule.ROLE_NOT_ACCEPTED, slot.accepts.map { role -> role.name }) }
    }

    private fun exemption(exemption: Exemption): List<Finding> {
        val unknown = exemption.reviewed.filter { catalog.part(it) == null }.map { it.value }
        return listOfNotNull(
            exemption.finding(ScreenRule.EXEMPTION_REASON_MISSING).takeUnless { exemption.reason.hasVisibleText() },
            exemption.finding(ScreenRule.EXEMPTION_REVIEW_MISSING).takeIf { exemption.reviewed.isEmpty() },
            exemption.finding(ScreenRule.UNKNOWN_PART, unknown).takeIf { unknown.isNotEmpty() },
            exemption.finding(ScreenRule.EXEMPTION_EMPTY).takeIf {
                exemption.pieces.none() ||
                    exemption.pieces.any { !it.content.hasVisibleText() }
            },
        ) + unreadable(exemption)
    }

    private fun unreadable(exemption: Exemption): List<Finding> =
        exemption.pieces
            .filter { it.content.hasVisibleText() && !PieceFormat.accepts(it) }
            .map { exemption.finding(ScreenRule.PIECE_INVALID, listOf(it.kind.name, it.content.take(MAX_CONTENT))) }

    private fun Element.finding(
        rule: ScreenRule,
        values: List<String> = emptyList(),
    ) = Finding(rule, listOf(id.value), values)

    private companion object {
        // 틀린 값을 알아볼 만큼만 돌려준다.
        const val MAX_CONTENT = 40
    }
}
