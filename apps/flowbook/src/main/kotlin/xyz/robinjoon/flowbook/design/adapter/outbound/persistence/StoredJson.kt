package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** 저장하는 글의 형식 번호. 읽는 방법이 달라지면 올리고, 옛 번호로 저장한 글도 읽을 수 있게 남겨 둔다. */
internal const val STORED_FORMAT = 1

internal val storedJson: JsonMapper = JsonMapper.builder().build()

internal fun readStored(
    text: String,
    format: Int,
): JsonNode {
    check(format == STORED_FORMAT) { "Stored format $format is not supported." }
    return storedJson.readTree(text)
}

/** 비어 있는 값은 저장하지 않는다. 읽을 때 기본값으로 채운다. */
internal fun fields(vararg entries: Pair<String, Any?>): Map<String, Any> =
    entries
        .mapNotNull { (name, value) -> value?.let { name to it } }
        .filterNot { (_, value) ->
            value == false || (value is Collection<*> && value.isEmpty()) || (value is Map<*, *> && value.isEmpty())
        }.toMap(LinkedHashMap())

internal fun JsonNode.text(name: String): String = required(name).asString()

internal fun JsonNode.textOrNull(name: String): String? = get(name)?.asString()

internal fun JsonNode.flag(name: String): Boolean = path(name).asBoolean(false)

internal fun JsonNode.texts(name: String): List<String> = path(name).values().map { it.asString() }

internal fun <T> JsonNode.items(
    name: String,
    read: (JsonNode) -> T,
): List<T> = path(name).values().map(read)

internal fun <T> JsonNode.entries(
    name: String,
    read: (JsonNode) -> T,
): Map<String, T> = path(name).properties().associate { (key, value) -> key to read(value) }

internal inline fun <reified E : Enum<E>> JsonNode.choice(name: String): E = enumValueOf(text(name))
