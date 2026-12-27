package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** 도구 입력이 틀린 곳과 거기에 적을 수 있는 값. */
internal class InvalidInputException(
    val at: String,
    val values: List<String> = emptyList(),
) : RuntimeException("invalid input at $at")

/** 도구 입력의 객체 하나. 틀리면 [at]으로 자리를 알려 준다. */
internal class JsonInput(
    private val json: JsonNode,
    private val at: String = "",
) {
    init {
        if (!json.isObject) throw InvalidInputException(at, listOf("object"))
    }

    val names: List<String> get() = json.propertyNames().toList()

    /** 잘못 적은 이름이 조용히 무시되지 않게 한다. */
    fun allow(vararg allowed: String): JsonInput {
        names.firstOrNull { it !in allowed }?.let { throw InvalidInputException(path(it), allowed.toList()) }
        return this
    }

    /** 이 가운데 처음으로 들어 있는 이름. 연산의 종류를 이름으로 구별한다. */
    fun kind(kinds: Collection<String>): String = kinds.firstOrNull(json::has) ?: throw InvalidInputException(at, kinds.toList())

    fun has(name: String): Boolean = json.has(name)

    fun text(name: String): String = textOrNull(name) ?: throw InvalidInputException(path(name), listOf("string"))

    // PostgreSQL은 글자 안의 NUL을 저장하지 못한다.
    fun textOrNull(name: String): String? {
        val found = value(name) ?: return null
        if (!found.isString || '\u0000' in found.stringValue()) throw InvalidInputException(path(name), listOf("string"))
        return found.stringValue()
    }

    fun int(name: String): Int = intOrNull(name) ?: throw InvalidInputException(path(name), listOf("integer"))

    fun intOrNull(name: String): Int? =
        value(name)?.let {
            if (it.isIntegralNumber &&
                it.canConvertToInt()
            ) {
                it.intValue()
            } else {
                throw InvalidInputException(path(name), listOf("integer"))
            }
        }

    fun flag(name: String): Boolean =
        value(name)?.let { if (it.isBoolean) it.booleanValue() else throw InvalidInputException(path(name), listOf("true", "false")) }
            ?: false

    fun child(name: String): JsonInput = JsonInput(value(name) ?: throw InvalidInputException(path(name), listOf("object")), path(name))

    fun children(name: String): List<JsonInput> = items(name).mapIndexed { index, item -> JsonInput(item, "${path(name)}/$index") }

    fun texts(name: String): List<String> =
        items(name).mapIndexed { index, item ->
            if (item.isString) item.stringValue() else throw InvalidInputException("${path(name)}/$index", listOf("string"))
        }

    /** 글자, 숫자, 참·거짓을 글자로 받는다. null은 그대로 둔다. */
    fun values(name: String): Map<String, String?> {
        val found = value(name) ?: return emptyMap()
        if (!found.isObject) throw InvalidInputException(path(name), listOf("object"))
        return found.properties().associate { (key, item) ->
            if (item.isContainer) throw InvalidInputException("${path(name)}/$key", listOf("string", "true", "false"))
            key to if (item.isNull) null else item.asString()
        }
    }

    inline fun <reified E : Enum<E>> choice(
        name: String,
        default: E? = null,
    ): E = textOrNull(name)?.let { choiceOf(it, name) } ?: default ?: throw InvalidInputException(path(name), codes<E>())

    inline fun <reified E : Enum<E>> choiceOrNull(name: String): E? = textOrNull(name)?.let { choiceOf(it, name) }

    inline fun <reified E : Enum<E>> choices(name: String): List<E> =
        texts(name).mapIndexed { index, text -> choiceOf(text, "$name/$index") }

    inline fun <reified E : Enum<E>> choiceOf(
        text: String,
        name: String,
    ): E = enumValues<E>().firstOrNull { it.code == text } ?: throw InvalidInputException(path(name), codes<E>())

    fun path(name: String): String = if (at.isEmpty()) name else "$at/$name"

    fun raw(name: String): JsonNode? = value(name)

    private fun value(name: String): JsonNode? = json.get(name)?.takeUnless { it.isNull }

    private fun items(name: String): List<JsonNode> {
        val found = value(name) ?: return emptyList()
        if (!found.isArray) throw InvalidInputException(path(name), listOf("array"))
        return found.values().toList()
    }
}

/** 도구에서는 열거형을 소문자로 적는다. */
internal val Enum<*>.code: String get() = name.lowercase()

internal inline fun <reified E : Enum<E>> codes(): List<String> = enumValues<E>().map { it.code }

/** 비어 있는 값을 빼서 응답을 줄인다. */
internal fun compact(vararg entries: Pair<String, Any?>): Map<String, Any> =
    entries
        .mapNotNull { (name, value) -> value?.let { name to it } }
        .filterNot { (_, value) ->
            value == false || (value is Collection<*> && value.isEmpty()) || (value is Map<*, *> && value.isEmpty())
        }.toMap(LinkedHashMap())

/** 답에 적을 때의 바이트 수. */
internal fun jsonSize(value: Any): Int = JsonMapper.shared().writeValueAsBytes(value).size
