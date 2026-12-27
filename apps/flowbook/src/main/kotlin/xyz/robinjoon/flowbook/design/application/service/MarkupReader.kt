package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.MarkupRule
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Piece
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule

/**
 * 화면을 적은 글을 부품으로 옮긴다.
 *
 * 부품 계약에 맞는지는 도메인이 판정하므로 여기서는 옮길 수 없는 것만 [problems]에 남긴다. [catalog]가 없으면 도메인이
 * 본문을 거절하므로 아는 만큼만 옮긴다.
 */
internal class MarkupReader(
    private val node: NodeId,
    private val catalog: PartCatalog?,
    private val ids: ElementIds,
) {
    private val found = mutableListOf<Finding>()
    val problems: List<Finding> get() = found.toList()

    fun read(body: List<Markup>): List<Element> = body.map(::element)

    private fun element(markup: Markup): Element {
        val id = markup.attributes[EL]?.let(::ElementId) ?: ids.next(markup.tag)
        return if (markup.tag == EXCEPTION) exemption(id, markup) else partUse(id, markup)
    }

    private fun partUse(
        id: ElementId,
        markup: Markup,
    ): PartUse {
        val spec = catalog?.part(PartId(markup.tag))
        val given = markup.attributes.filterKeys { it !in reserved }.mapValues { (name, value) -> typed(spec?.input(name)?.type, value) }
        return PartUse(
            id = id,
            part = PartId(markup.tag),
            inputs = given + textInput(id, markup, spec),
            slots = slots(id, markup, spec),
            connection = Connection(transitions(markup), markup.attributes[STAY]),
            display = Display(state(id, markup, spec), markup.flag(REPEAT), !markup.flag(HIDDEN)),
        )
    }

    private fun state(
        id: ElementId,
        markup: Markup,
        spec: PartSpec?,
    ): PartState {
        if (STATE !in markup.attributes) return PartState.DEFAULT
        val name = markup.attributes[STATE].orEmpty()
        val state = PartState.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (state ==
            null
        ) {
            found += Finding(ScreenRule.STATE_NOT_SUPPORTED, listOf(node.value, id.value), spec?.states.orEmpty().map { it.name })
        }
        return state ?: PartState.DEFAULT
    }

    // 자리가 없는 부품의 글자는 첫 번째 글자 입력값이다.
    private fun textInput(
        id: ElementId,
        markup: Markup,
        spec: PartSpec?,
    ): Map<String, InputValue> {
        if (markup.text.isEmpty() || spec == null) return emptyMap()
        val input = spec.inputs.firstOrNull { it.type == InputType.Text }
        if (spec.slots.isNotEmpty() || input == null || input.name in markup.attributes) {
            found += Finding(MarkupRule.TEXT_NOT_ALLOWED, listOf(node.value, id.value))
            return emptyMap()
        }
        return mapOf(input.name to InputValue.Text(markup.text))
    }

    private fun slots(
        id: ElementId,
        markup: Markup,
        spec: PartSpec?,
    ): Map<String, List<Element>> {
        val (named, bare) = markup.children.partition { it.tag == SLOT }
        val slots = LinkedHashMap<String, List<Element>>()
        if (bare.isNotEmpty()) slots[onlySlot(id, spec)] = read(bare)
        for (slot in named) {
            val name = slotName(id, slot)
            slots[name] = slots[name].orEmpty() + read(slot.children)
        }
        return slots
    }

    private fun slotName(
        id: ElementId,
        slot: Markup,
    ): String {
        found += (slot.attributes.keys - NAME).map { Finding(MarkupRule.UNKNOWN_ATTRIBUTE, listOf(node.value, id.value, it)) }
        if (slot.text.isNotEmpty()) found += Finding(MarkupRule.TEXT_NOT_ALLOWED, listOf(node.value, id.value))
        if (slot.attributes[NAME] == null) found += Finding(MarkupRule.SLOT_NAME_NEEDED, listOf(node.value, id.value))
        return slot.attributes[NAME].orEmpty()
    }

    private fun onlySlot(
        id: ElementId,
        spec: PartSpec?,
    ): String {
        val names = spec?.slots.orEmpty().map { it.name }
        if (names.size > 1) found += Finding(MarkupRule.SLOT_NAME_NEEDED, listOf(node.value, id.value), names)
        if (spec != null && names.isEmpty()) found += Finding(ScreenRule.UNKNOWN_SLOT, listOf(node.value, id.value))
        return names.firstOrNull().orEmpty()
    }

    private fun exemption(
        id: ElementId,
        markup: Markup,
    ): Exemption {
        found +=
            (markup.attributes.keys - exceptionAttributes).map { Finding(MarkupRule.UNKNOWN_ATTRIBUTE, listOf(node.value, id.value, it)) }
        if (markup.text.isNotEmpty()) found += Finding(MarkupRule.TEXT_NOT_ALLOWED, listOf(node.value, id.value))
        return Exemption(
            id = id,
            reason = markup.attributes[REASON].orEmpty(),
            reviewed = markup.words(TRIED).map(::PartId),
            pieces = markup.children.mapNotNull { piece(id, it) },
            transitions = transitions(markup),
            visible = !markup.flag(HIDDEN),
        )
    }

    private fun piece(
        id: ElementId,
        markup: Markup,
    ): Piece? {
        // 조각 안에 적은 태그는 그릴 수 없다. 조용히 버리지 않고 모르는 조각으로 알린다.
        val form = PieceForm.entries.firstOrNull { it.tag == markup.tag }
        val unknown = markup.children.map { it.tag } + listOfNotNull(markup.tag.takeIf { form == null })
        found +=
            unknown.map {
                Finding(
                    MarkupRule.UNKNOWN_PIECE,
                    listOf(node.value, id.value, it),
                    PieceForm.entries.map { piece ->
                        piece.tag
                    },
                )
            }
        if (form == null) return null
        if (form.attribute != null &&
            markup.text.isNotEmpty()
        ) {
            found += Finding(MarkupRule.TEXT_NOT_ALLOWED, listOf(node.value, id.value, markup.tag))
        }
        found +=
            (markup.attributes.keys - form.attribute).map { Finding(MarkupRule.UNKNOWN_ATTRIBUTE, listOf(node.value, id.value, "$it")) }
        return Piece(form.kind, if (form.attribute == null) markup.text else markup.attributes[form.attribute].orEmpty())
    }

    private fun transitions(markup: Markup) = markup.words(GO).map(::TransitionId)

    private fun Markup.words(name: String) = attributes[name].orEmpty().split(' ', '\n', '\t').filter { it.isNotEmpty() }

    private fun Markup.flag(name: String) = name in attributes && attributes[name] != "false"

    companion object {
        const val EL = "el"
        const val GO = "go"
        const val STAY = "stay"
        const val STATE = "state"
        const val REPEAT = "repeat"
        const val HIDDEN = "hidden"
        const val SLOT = "slot"
        const val NAME = "name"
        const val EXCEPTION = "exception"
        const val REASON = "reason"
        const val TRIED = "tried"
        private val reserved = setOf(EL, GO, STAY, STATE, REPEAT, HIDDEN)
        private val exceptionAttributes = setOf(EL, GO, HIDDEN, REASON, TRIED)

        /** 형식에 맞지 않으면 글자로 남겨 도메인이 받을 수 있는 값을 알려 주게 한다. */
        fun typed(
            type: InputType?,
            value: String?,
        ): InputValue =
            when {
                value == null -> InputValue.Flag(true)
                type == InputType.Flag && value in setOf("true", "") -> InputValue.Flag(true)
                type == InputType.Flag && value == "false" -> InputValue.Flag(false)
                type == InputType.Image -> InputValue.Image(value)
                else -> InputValue.Text(value)
            }
    }
}
