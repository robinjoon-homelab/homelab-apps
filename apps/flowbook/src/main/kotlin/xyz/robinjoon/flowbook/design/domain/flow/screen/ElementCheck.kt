package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.duplicateIds
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.invalidIds

/** 요소가 부품 계약과 그래프에 맞는지 본다. 상태에서 다시 보일 수 있으므로 숨긴 요소도 검사한다. */
internal class ElementCheck(
    private val catalog: PartCatalog,
    private val usable: Set<TransitionId>,
) {
    fun findings(elements: List<Element>): List<Finding> {
        val ids = elements.map { listOf(it.id.value) }
        return invalidIds(ids) + duplicateIds(ids) + elements.flatMap(::element)
    }

    private fun element(element: Element): List<Finding> =
        foreignTransitions(element) +
            when (element) {
                is PartUse -> partUse(element)
                is Exemption -> exemption(element)
            }

    private fun foreignTransitions(element: Element): List<Finding> {
        val foreign = element.transitions.filter { it !in usable }
        return if (foreign.isEmpty()) emptyList() else listOf(element.finding(ScreenRule.FOREIGN_TRANSITION, foreign.map { it.value }))
    }

    private fun partUse(use: PartUse): List<Finding> {
        val spec = catalog.part(use.part) ?: return listOf(use.finding(ScreenRule.UNKNOWN_PART, listOf(use.part.value)))
        val unconnected = spec.role.interactive && use.transitions.isEmpty() && use.connection.reasonForNone.isNullOrBlank()
        return use.inputs.mapNotNull { (name, value) -> given(use, spec, name to value) } +
            spec.inputs.filter { it.mustBeGiven && it.name !in use.inputs }.map { missing(use, it) } +
            use.slots.flatMap { (name, children) -> slot(use, spec.slot(name), name to children) } +
            listOfNotNull(use.finding(ScreenRule.CONNECTION_MISSING).takeIf { unconnected })
    }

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
            exemption.finding(ScreenRule.EXEMPTION_REASON_MISSING).takeIf { exemption.reason.isBlank() },
            exemption.finding(ScreenRule.EXEMPTION_REVIEW_MISSING).takeIf { exemption.reviewed.isEmpty() },
            exemption.finding(ScreenRule.UNKNOWN_PART, unknown).takeIf { unknown.isNotEmpty() },
            exemption.finding(ScreenRule.EXEMPTION_EMPTY).takeIf { exemption.pieces.isEmpty() },
        )
    }

    private fun Element.finding(
        rule: ScreenRule,
        values: List<String> = emptyList(),
    ) = Finding(rule, listOf(id.value), values)
}
