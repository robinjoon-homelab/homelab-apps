package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartState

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
            is ScreenBody -> if (body.places(element)) ScreenBody(body.elements.updated()) else null
            is StateBody -> onState(body)
        }

    // 상태에서 새로 놓은 요소는 그 자리에서 고친다. 화면에서 물려받은 요소는 입력값과 상태만 달라질 수 있다.
    private fun onState(body: StateBody): StateBody? {
        if (body.places(element)) return StateBody(body.edits.map(::updated))
        val values = inputs.mapNotNull { (name, value) -> value?.let { name to it } }.toMap()
        if (connection != null || values.size < inputs.size) return null
        val earlier = body.edits.filterIsInstance<Edit.Change>().firstOrNull { it.target == element }
        val merged = Edit.Change(element, earlier?.inputs.orEmpty() + values, state ?: earlier?.state)
        return StateBody(if (earlier == null) body.edits + merged else body.edits.map { if (it === earlier) merged else it })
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

    private fun Map<String, InputValue>.updated(): Map<String, InputValue> =
        (this + inputs).mapNotNull { (name, value) -> value?.let { name to it } }.toMap()

    private fun Body.places(id: ElementId): Boolean = placed().any { it.id == id }
}
