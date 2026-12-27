package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.flag
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.texts
import xyz.robinjoon.flowbook.design.application.model.KitOp
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.PartLook
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.Usage

/** 토큰과 부품을 짧은 JSON으로 적고 읽는다. */
internal object KitJson {
    private const val ANY = "any"
    private val types = listOf("text", "flag", "choice", "image")

    fun op(json: JsonInput): KitOp =
        when (json.kind(listOf("token", "part", "drop", "publish"))) {
            "token" -> {
                KitOp.Change(KitChange.PutToken(token(json.allow("token").child("token"))))
            }

            "part" -> {
                KitOp.Change(KitChange.PutPart(part(json.allow("part").child("part"))))
            }

            "drop" -> {
                KitOp.Change(drop(json.allow("drop").child("drop")))
            }

            else -> {
                KitOp.Publish.also {
                    if (!json
                            .allow(
                                "publish",
                            ).flag("publish")
                    ) {
                        throw InvalidInputException(json.path("publish"), listOf("true"))
                    }
                }
            }
        }

    private fun drop(json: JsonInput): KitChange =
        when (json.allow("token", "part").kind(listOf("token", "part"))) {
            "token" -> KitChange.RemoveToken(json.text("token"))
            else -> KitChange.RemovePart(PartId(json.text("part")))
        }

    /** [ids]를 적으면 그 부품과 토큰만 자세히 준다. 모양은 길어서 [look]일 때만 준다. */
    fun write(
        design: KitDesign,
        ids: List<String>,
        look: Boolean,
    ): Map<String, Any> =
        if (ids.isEmpty()) {
            compact(
                "parts" to design.parts.map { listOf(it.id.value, it.spec.role.code, it.name) },
                "tokens" to design.tokens.map { listOf(it.name, it.kind.code) },
            )
        } else {
            compact(
                "parts" to design.parts.filter { it.id.value in ids }.map { part(it, look) },
                "tokens" to design.tokens.filter { it.name in ids }.map(::token),
            )
        }

    fun token(token: Token) = compact("name" to token.name, "kind" to token.kind.code, "value" to token.value, "usage" to token.usage)

    private fun token(json: JsonInput): Token {
        json.allow("name", "kind", "value", "usage")
        return Token(json.text("name"), json.choice("kind"), json.text("value"), json.textOrNull("usage").orEmpty())
    }

    fun part(
        part: Part,
        look: Boolean = true,
    ): Map<String, Any> =
        compact(
            "id" to part.id.value,
            "role" to part.spec.role.code,
            "name" to part.name,
            "use" to part.usage.whenToUse,
            "avoid" to part.usage.whenNotToUse,
            "states" to part.spec.states.map { it.code },
            "inputs" to part.spec.inputs.map(::input),
            "slots" to part.spec.slots.map { compact("name" to it.name, "accepts" to accepts(it)) },
            "look" to part.look?.takeIf { look }?.let { mapOf("html" to it.html, "css" to it.css) },
        )

    private fun accepts(slot: Slot): Any = if (slot.accepts.size == Role.entries.size) ANY else slot.accepts.map { it.code }

    private fun part(json: JsonInput): Part {
        json.allow("id", "role", "name", "use", "avoid", "states", "inputs", "slots", "look")
        return Part(
            spec =
                PartSpec(
                    id = PartId(json.text("id")),
                    role = json.choice("role"),
                    inputs = json.children("inputs").map(::input),
                    slots = json.children("slots").map(::slot),
                    states = json.choices<PartState>("states").toSet(),
                ),
            name = json.textOrNull("name").orEmpty(),
            usage = Usage(json.textOrNull("use").orEmpty(), json.textOrNull("avoid").orEmpty()),
            look = if (json.has("look")) look(json.child("look").allow("html", "css")) else null,
        )
    }

    private fun look(json: JsonInput) = PartLook(json.text("html"), json.textOrNull("css").orEmpty())

    private fun slot(json: JsonInput): Slot {
        json.allow("name", "accepts")
        // 역할은 목록으로 적으므로 ["any"]로 적는 일이 잦다. 뜻이 분명하니 그대로 받는다.
        val accepts = json.raw("accepts")
        val single = if (accepts?.isArray == true && accepts.size() == 1) accepts.path(0) else accepts
        val any = single?.let { it.isString && it.stringValue() == ANY } == true
        return Slot(json.text("name"), if (any) Role.entries.toSet() else json.choices<Role>("accepts").toSet())
    }

    private fun input(input: Input): Map<String, Any> {
        val type = input.type
        val default =
            when (val value = input.default) {
                is InputValue.Text -> value.value
                is InputValue.Flag -> value.on
                is InputValue.Image -> value.asset
                null -> null
            }
        return compact(
            "name" to input.name,
            "type" to types.first { typeOf(it, emptyList())::class == type::class },
            "options" to (type as? InputType.Choice)?.options,
            "required" to input.required,
        ) + listOfNotNull(default?.let { "default" to it })
    }

    private fun input(json: JsonInput): Input {
        json.allow("name", "type", "options", "required", "default")
        val name = json.text("type")
        if (name !in types) throw InvalidInputException(json.path("type"), types)
        val type = typeOf(name, json.texts("options"))
        return Input(json.text("name"), type, json.flag("required"), default(json, type))
    }

    private fun typeOf(
        name: String,
        options: List<String>,
    ): InputType =
        when (name) {
            "text" -> InputType.Text
            "flag" -> InputType.Flag
            "choice" -> InputType.Choice(options)
            else -> InputType.Image
        }

    // 형식에 맞는지는 도메인이 판정한다.
    private fun default(
        json: JsonInput,
        type: InputType,
    ): InputValue? {
        val value = json.raw("default") ?: return null
        return when {
            value.isBoolean -> InputValue.Flag(value.booleanValue())
            type == InputType.Image -> InputValue.Image(value.asString())
            else -> InputValue.Text(value.asString())
        }
    }
}
