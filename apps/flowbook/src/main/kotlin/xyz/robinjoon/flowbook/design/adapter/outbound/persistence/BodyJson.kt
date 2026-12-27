package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Piece
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

internal object BodyJson {
    fun write(body: Body): Map<String, Any> =
        when (body) {
            is ScreenBody -> mapOf("elements" to body.elements.map(::element))
            is StateBody -> mapOf("edits" to body.edits.map(::edit))
        }

    fun read(json: JsonNode): Body =
        if (json.has("edits")) StateBody(json.items("edits", ::edit)) else ScreenBody(json.items("elements", ::element))

    private fun element(element: Element): Map<String, Any> =
        when (element) {
            is PartUse -> {
                fields(
                    "id" to element.id.value,
                    "part" to element.part.value,
                    "inputs" to element.inputs.mapValues { it.value.stored() },
                    "slots" to element.slots.mapValues { it.value.map(::element) },
                    "go" to element.transitions.map { it.value },
                    "stay" to element.connection.reasonForNone,
                    "state" to
                        element.display.state
                            .takeIf { it != PartState.DEFAULT }
                            ?.name,
                    "repeat" to element.display.repeated,
                    "hidden" to !element.visible,
                )
            }

            is Exemption -> {
                fields(
                    "id" to element.id.value,
                    "reason" to element.reason,
                    "tried" to element.reviewed.map { it.value },
                    "pieces" to element.pieces.map { fields("kind" to it.kind.name, "content" to it.content) },
                    "go" to element.transitions.map { it.value },
                    "hidden" to !element.visible,
                )
            }
        }

    private fun element(json: JsonNode): Element {
        val id = ElementId(json.text("id"))
        val transitions = json.texts("go").map(::TransitionId)
        if (json.has("part")) {
            return PartUse(
                id = id,
                part = PartId(json.text("part")),
                inputs = json.entries("inputs", JsonNode::inputValue),
                slots = json.entries("slots") { it.values().map(::element) },
                connection = Connection(transitions, json.textOrNull("stay")),
                display = Display(state(json) ?: PartState.DEFAULT, json.flag("repeat"), !json.flag("hidden")),
            )
        }
        val pieces = json.items("pieces") { Piece(it.choice("kind"), it.text("content")) }
        return Exemption(id, json.text("reason"), json.texts("tried").map(::PartId), pieces, transitions, !json.flag("hidden"))
    }

    private fun state(json: JsonNode): PartState? = json.textOrNull("state")?.let { enumValueOf<PartState>(it) }

    private fun edit(edit: Edit): Map<String, Any?> {
        val rest =
            when (edit) {
                is Edit.Change -> {
                    fields("set" to edit.target.value) + ("inputs" to edit.inputs.mapValues { it.value?.stored() }) +
                        fields("state" to edit.state?.name)
                }

                is Edit.Hide -> {
                    fields("hide" to edit.target.value)
                }

                is Edit.Show -> {
                    fields("show" to edit.target.value)
                }

                is Edit.Replace -> {
                    fields("replace" to edit.target.value)
                }

                is Edit.Insert -> {
                    position(edit)
                }
            }
        return rest + fields("elements" to edit.elements.map(::element))
    }

    private fun position(edit: Edit.Insert): Map<String, Any> =
        when (val position = edit.position) {
            Position.Before -> fields("before" to edit.target.value)
            Position.After -> fields("after" to edit.target.value)
            is Position.Into -> fields("into" to edit.target.value, "slot" to position.slot)
        }

    private fun edit(json: JsonNode): Edit {
        val kind = editKinds.first(json::has)
        val target = ElementId(json.text(kind))
        val elements = json.items("elements", ::element)
        return when (kind) {
            "set" -> Edit.Change(target, json.entries("inputs") { if (it.isNull) null else it.inputValue() }, state(json))
            "hide" -> Edit.Hide(target)
            "show" -> Edit.Show(target)
            "replace" -> Edit.Replace(target, elements)
            "before" -> Edit.Insert(target, Position.Before, elements)
            "after" -> Edit.Insert(target, Position.After, elements)
            else -> Edit.Insert(target, Position.Into(json.text("slot")), elements)
        }
    }

    private val editKinds = listOf("set", "hide", "show", "replace", "before", "after", "into")
}
