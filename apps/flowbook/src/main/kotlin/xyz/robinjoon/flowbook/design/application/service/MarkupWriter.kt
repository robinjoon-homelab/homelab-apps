package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.BodyText
import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.StateOp
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Piece
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

/** 저장한 본문을 [MarkupReader]가 그대로 다시 읽을 수 있는 글로 옮긴다. */
internal class MarkupWriter(
    private val catalog: PartCatalog?,
) {
    fun write(body: Body): BodyText =
        when (body) {
            is ScreenBody -> BodyText.Screen(write(body.elements))
            is StateBody -> BodyText.State(body.edits.map(::change))
        }

    fun write(elements: List<Element>): List<Markup> = elements.map(::element)

    private fun change(edit: Edit): StateOp =
        when (edit) {
            is Edit.Change -> {
                StateOp.Change(
                    edit.target,
                    edit.inputs.mapValues { (_, value) ->
                        value?.let { text(it) ?: "true" }
                    },
                    edit.state,
                )
            }

            is Edit.Hide -> {
                StateOp.Hide(edit.target)
            }

            is Edit.Show -> {
                StateOp.Show(edit.target)
            }

            is Edit.Replace -> {
                StateOp.Replace(edit.target, write(edit.elements))
            }

            is Edit.Insert -> {
                StateOp.Insert(edit.target, edit.position, write(edit.elements))
            }
        }

    private fun element(element: Element): Markup =
        when (element) {
            is PartUse -> partUse(element)
            is Exemption -> exemption(element)
        }

    private fun partUse(use: PartUse): Markup {
        val spec = catalog?.part(use.part)
        val content = spec?.let { textInput(it, use) }
        val attributes = LinkedHashMap<String, String?>()
        attributes[MarkupReader.EL] = use.id.value
        for ((name, value) in use.inputs) if (name != content) attributes[name] = text(value)
        attributes += going(use.transitions, use.connection.reasonForNone)
        if (use.display.state != PartState.DEFAULT) {
            attributes[MarkupReader.STATE] =
                use.display.state.name
                    .lowercase()
        }
        if (use.display.repeated) attributes[MarkupReader.REPEAT] = null
        if (!use.visible) attributes[MarkupReader.HIDDEN] = null
        return Markup(use.part.value, attributes, slots(use, spec), content?.let { text(use.inputs.getValue(it)) }.orEmpty())
    }

    // 앞뒤 공백은 읽을 때 사라지므로 그런 글자는 속성으로 적는다.
    private fun textInput(
        spec: PartSpec,
        use: PartUse,
    ): String? {
        val input = spec.inputs.firstOrNull { it.type == InputType.Text && spec.slots.isEmpty() } ?: return null
        val value = (use.inputs[input.name] as? InputValue.Text)?.value
        return input.name.takeIf { !value.isNullOrEmpty() && value == value.trim() }
    }

    private fun slots(
        use: PartUse,
        spec: PartSpec?,
    ): List<Markup> {
        val filled = use.slots.filterValues { it.isNotEmpty() }
        val only = spec?.slots?.singleOrNull()?.name
        if (filled.keys == setOf(only)) return write(filled.values.single())
        return filled.map { (name, children) -> Markup(MarkupReader.SLOT, mapOf(MarkupReader.NAME to name), write(children)) }
    }

    private fun exemption(exemption: Exemption): Markup {
        val attributes = LinkedHashMap<String, String?>()
        attributes[MarkupReader.EL] = exemption.id.value
        attributes[MarkupReader.REASON] = exemption.reason
        attributes[MarkupReader.TRIED] = exemption.reviewed.joinToString(" ")
        attributes += going(exemption.transitions, null)
        if (!exemption.visible) attributes[MarkupReader.HIDDEN] = null
        return Markup(MarkupReader.EXCEPTION, attributes, exemption.pieces.map(::piece))
    }

    private fun piece(piece: Piece): Markup {
        val form = PieceForm.of(piece.kind)
        return if (form.attribute ==
            null
        ) {
            Markup(form.tag, text = piece.content)
        } else {
            Markup(form.tag, mapOf(form.attribute to piece.content))
        }
    }

    private fun going(
        transitions: List<TransitionId>,
        stay: String?,
    ): Map<String, String> =
        listOfNotNull(
            transitions.joinToString(" ").takeIf { it.isNotEmpty() }?.let { MarkupReader.GO to it },
            stay?.let { MarkupReader.STAY to it },
        ).toMap()

    // 켜진 표시는 이름만 적는다.
    private fun text(value: InputValue): String? =
        when (value) {
            is InputValue.Text -> value.value
            is InputValue.Image -> value.asset
            is InputValue.Flag -> if (value.on) null else "false"
        }
}
