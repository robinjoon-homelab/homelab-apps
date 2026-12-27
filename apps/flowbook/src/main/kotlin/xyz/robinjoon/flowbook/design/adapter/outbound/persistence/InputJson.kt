package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.domain.InputValue

internal fun InputValue.stored(): Any =
    when (this) {
        is InputValue.Text -> value
        is InputValue.Flag -> on
        is InputValue.Image -> mapOf("image" to asset)
    }

internal fun JsonNode.inputValue(): InputValue =
    when {
        isBoolean -> InputValue.Flag(booleanValue())
        isObject -> InputValue.Image(text("image"))
        else -> InputValue.Text(asString())
    }
