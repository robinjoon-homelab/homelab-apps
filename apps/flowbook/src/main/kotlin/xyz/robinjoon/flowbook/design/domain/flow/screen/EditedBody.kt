package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule

internal class EditedBody(
    val body: ScreenBody,
    val findings: List<Finding>,
)

/** 다른 점을 적은 순서대로 적용한다. */
internal fun ScreenBody.edited(edits: List<Edit>): EditedBody {
    var body = this
    val findings = mutableListOf<Finding>()
    for (edit in edits) {
        findings += edit.problems(body.flattened().firstOrNull { it.id == edit.target })
        body = ScreenBody(body.elements.edited(edit))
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
        is Edit.ChangeInputs -> listOf(if (found is PartUse) found.copy(inputs = found.inputs + inputs) else found)
        is Edit.Hide -> listOf(found.withVisible(false))
        is Edit.Show -> listOf(found.withVisible(true))
        is Edit.Replace -> listOf(element)
        is Edit.Insert -> inserted(found)
    }

private fun Edit.Insert.inserted(found: Element): List<Element> =
    when (position) {
        Position.Before -> listOf(element, found)
        Position.After -> listOf(found, element)
        is Position.Into -> listOf(if (found is PartUse) found.filled(position.slot, element) else found)
    }

private fun PartUse.filled(
    slot: String,
    child: Element,
): PartUse = copy(slots = slots + (slot to slots[slot].orEmpty() + child))

// 예외에는 입력값도 자리도 없다.
private fun Edit.problems(found: Element?): List<Finding> =
    when {
        found == null -> listOf(Finding(IdRule.UNKNOWN_ID, listOf(target.value)))
        found is PartUse -> emptyList()
        this is Edit.ChangeInputs -> inputs.keys.map { Finding(ScreenRule.UNKNOWN_INPUT, listOf(target.value, it)) }
        this is Edit.Insert && position is Position.Into -> listOf(Finding(ScreenRule.UNKNOWN_SLOT, listOf(target.value, position.slot)))
        else -> emptyList()
    }
