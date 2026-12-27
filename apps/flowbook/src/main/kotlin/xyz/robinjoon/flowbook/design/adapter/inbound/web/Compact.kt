package xyz.robinjoon.flowbook.design.adapter.inbound.web

/** 비어 있는 값을 빼서 응답을 줄인다. */
internal fun compact(vararg entries: Pair<String, Any?>): Map<String, Any> =
    entries
        .mapNotNull { (name, value) -> value?.let { name to it } }
        .filterNot { (_, value) ->
            value == false || (value is Collection<*> && value.isEmpty()) || (value is Map<*, *> && value.isEmpty())
        }.toMap(LinkedHashMap())
