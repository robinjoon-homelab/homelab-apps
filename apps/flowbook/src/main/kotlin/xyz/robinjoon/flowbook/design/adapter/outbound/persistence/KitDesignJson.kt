package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.PartLook
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.Usage

internal object KitDesignJson {
    fun write(design: KitDesign): String =
        storedJson.writeValueAsString(mapOf("tokens" to design.tokens.map(::token), "parts" to design.parts.map(::part)))

    fun read(
        text: String,
        format: Int,
    ): KitDesign {
        val json = readStored(text, format)
        return KitDesign(json.items("tokens", ::token), json.items("parts", ::part))
    }

    private fun token(token: Token) =
        fields("name" to token.name, "kind" to token.kind.name, "value" to token.value, "usage" to token.usage)

    private fun token(json: JsonNode) = Token(json.text("name"), json.choice("kind"), json.text("value"), json.text("usage"))

    private fun part(part: Part): Map<String, Any> =
        fields(
            "id" to part.id.value,
            "role" to part.spec.role.name,
            "name" to part.name,
            "use" to part.usage.whenToUse,
            "avoid" to part.usage.whenNotToUse,
            "look" to part.look?.let { mapOf("html" to it.html, "css" to it.css) },
            "states" to part.spec.states.map { it.name },
            "inputs" to part.spec.inputs.map(::input),
            "slots" to part.spec.slots.map { slot -> fields("name" to slot.name, "accepts" to slot.accepts.map { it.name }) },
        )

    private fun part(json: JsonNode): Part =
        Part(
            spec =
                PartSpec(
                    id = PartId(json.text("id")),
                    role = json.choice("role"),
                    inputs = json.items("inputs", ::input),
                    slots = json.items("slots", ::slot),
                    states = json.texts("states").map { enumValueOf<PartState>(it) }.toSet(),
                ),
            name = json.text("name"),
            usage = Usage(json.text("use"), json.text("avoid")),
            look = json.get("look")?.let { PartLook(it.text("html"), it.text("css")) },
        )

    private fun slot(json: JsonNode) = Slot(json.text("name"), json.texts("accepts").map { enumValueOf<Role>(it) }.toSet())

    private fun input(input: Input): Map<String, Any> {
        val (type, options) =
            when (val type = input.type) {
                InputType.Text -> "TEXT" to null
                InputType.Flag -> "FLAG" to null
                is InputType.Choice -> "CHOICE" to type.options
                InputType.Image -> "IMAGE" to null
            }
        val default = input.default?.let { mapOf("default" to it.stored()) }.orEmpty()
        return fields("name" to input.name, "type" to type, "options" to options, "required" to input.required) + default
    }

    private fun input(json: JsonNode): Input {
        val type =
            when (val type = json.text("type")) {
                "TEXT" -> InputType.Text
                "FLAG" -> InputType.Flag
                "CHOICE" -> InputType.Choice(json.texts("options"))
                "IMAGE" -> InputType.Image
                else -> error("Stored input type $type is not supported.")
            }
        return Input(json.text("name"), type, json.flag("required"), json.get("default")?.inputValue())
    }
}
