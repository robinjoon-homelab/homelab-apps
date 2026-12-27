package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.withoutNulls

/** 적용하다가 한도를 넘으면 [body]가 null이다. */
internal class EditedBody(
    val body: ScreenBody?,
    val findings: List<Finding>,
)

/** 다른 점을 적은 순서대로 적용한다. */
internal fun ScreenBody.edited(edits: List<Edit>): EditedBody {
    var body = this
    val findings = mutableListOf<Finding>()
    for (edit in edits) {
        findings += edit.problems(body.placed().firstOrNull { it.id == edit.target })
        body = ScreenBody(body.elements.edited(edit))
        // 모두 적용한 뒤에 보면 그 전에 스택이나 메모리가 넘친다.
        val excess = if (edit.elements.isEmpty()) null else body.excess()
        if (excess != null) return EditedBody(null, findings + excess)
    }
    return EditedBody(body, findings)
}

private fun List<Element>.edited(edit: Edit): List<Element> =
    flatMap { element ->
        when {
            element.id == edit.target -> edit.on(element)
            element is PartUse -> listOf(element.copy(slots = element.slots.mapValues { it.value.edited(edit) }))
            else -> listOf(element)
        }
    }

private fun Edit.on(found: Element): List<Element> =
    when (this) {
        is Edit.Change -> listOf(if (found is PartUse) found.changed(this) else found)
        is Edit.Hide -> listOf(found.withVisible(false))
        is Edit.Show -> listOf(found.withVisible(true))
        is Edit.Replace -> elements
        is Edit.Insert -> inserted(found)
    }

private fun PartUse.changed(edit: Edit.Change): PartUse =
    copy(inputs = (inputs + edit.inputs).withoutNulls(), display = display.copy(state = edit.state ?: display.state))

private fun Edit.Insert.inserted(found: Element): List<Element> =
    when (position) {
        Position.Before -> elements + found
        Position.After -> listOf(found) + elements
        is Position.Into -> listOf(if (found is PartUse) found.filled(position.slot, elements) else found)
    }

private fun PartUse.filled(
    slot: String,
    children: List<Element>,
): PartUse = copy(slots = slots + (slot to slots[slot].orEmpty() + children))

/** 예외에는 부품의 입력값도 상태도 없다. */
internal fun unknownOnExemption(
    target: List<String>,
    inputs: Set<String>,
    state: PartState?,
): List<Finding> =
    inputs.map { Finding(ScreenRule.UNKNOWN_INPUT, target + it) } +
        listOfNotNull(state?.let { Finding(ScreenRule.STATE_NOT_SUPPORTED, target) })

// 예외에는 입력값도 자리도 없다.
private fun Edit.problems(found: Element?): List<Finding> =
    when {
        found == null -> listOf(Finding(IdRule.UNKNOWN_ID, listOf(target.value)))
        found is PartUse -> emptyList()
        this is Edit.Change -> unknownOnExemption(listOf(target.value), inputs.keys, state)
        this is Edit.Insert && position is Position.Into -> listOf(Finding(ScreenRule.UNKNOWN_SLOT, listOf(target.value, position.slot)))
        else -> emptyList()
    }
