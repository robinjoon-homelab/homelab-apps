package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.withoutNulls

/** 요소 하나의 입력값, 상태, 이동을 고친다. */
internal class ElementUpdate(
    private val element: ElementId,
    private val inputs: Map<String, InputValue?>,
    private val state: PartState?,
    private val connection: Connection?,
) {
    /** 고칠 요소가 이 본문에 없으면 null이다. */
    fun on(body: Body): Body? =
        when (body) {
            is ScreenBody -> if (body.elements.any(::holds)) ScreenBody(body.elements.updated()) else null
            is StateBody -> onState(body)
        }

    // 같은 요소를 여러 번 고쳤으면 마지막 것이 보인다. 앞에 합치면 저장했다고 답하고도 화면이 그대로다.
    private fun onState(body: StateBody): StateBody? {
        val placed = body.edits.indexOfLast { it.elements.any(::holds) }
        val changed = body.edits.indexOfLast { it is Edit.Change && it.target == element }
        if (placed > changed) return StateBody(body.edits.mapIndexed { index, edit -> if (index == placed) updated(edit) else edit })
        if (connection != null && placed < 0) return null
        return StateBody(
            reconnected(body.edits, placed).filterIndexed { index, _ -> index != changed } + merged(body.edits.getOrNull(changed)),
        )
    }

    // 맨 뒤에 둬야 그 사이에 요소를 없앤 상태라면 없는 요소라고 거절된다.
    private fun merged(earlier: Edit?): Edit {
        val change = earlier as? Edit.Change
        return Edit.Change(element, change?.inputs.orEmpty() + inputs, state ?: change?.state)
    }

    private fun reconnected(
        edits: List<Edit>,
        placed: Int,
    ): List<Edit> {
        val going = ElementUpdate(element, emptyMap(), null, connection)
        return edits.mapIndexed { index, edit -> if (index == placed) going.updated(edit) else edit }
    }

    private fun updated(edit: Edit): Edit =
        when (edit) {
            is Edit.Replace -> edit.copy(elements = edit.elements.updated())
            is Edit.Insert -> edit.copy(elements = edit.elements.updated())
            else -> edit
        }

    private fun List<Element>.updated(): List<Element> =
        map { found ->
            when {
                found.id == element -> updated(found)
                found is PartUse -> found.copy(slots = found.slots.mapValues { it.value.updated() })
                else -> found
            }
        }

    private fun updated(found: Element): Element =
        when (found) {
            is PartUse -> updated(found)
            is Exemption -> found.copy(transitions = connection?.transitions ?: found.transitions)
        }

    private fun updated(found: PartUse): PartUse =
        found.copy(
            inputs = found.inputs.updated(),
            connection = connection ?: found.connection,
            display = found.display.copy(state = state ?: found.display.state),
        )

    private fun Map<String, InputValue>.updated(): Map<String, InputValue> = (this + inputs).withoutNulls()

    private fun holds(found: Element): Boolean = ScreenBody(listOf(found)).placed().any { it.id == element }
}
