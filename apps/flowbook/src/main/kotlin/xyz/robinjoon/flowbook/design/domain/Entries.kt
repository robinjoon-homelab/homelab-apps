package xyz.robinjoon.flowbook.design.domain

/** 추가, 교체, 삭제를 차례로 적용하고 겹치거나 없는 ID를 모은다. 자리를 지키려고 넣은 순서를 유지한다. */
internal class Entries<K : Any, V : Any>(
    initial: Map<K, V>,
) {
    private val values = LinkedHashMap(initial)
    private val problems = mutableListOf<Finding>()

    val current: Map<K, V> get() = values.snapshot()
    val findings: List<Finding> get() = problems.toList()

    fun add(
        key: K,
        value: V,
    ) {
        if (values.putIfAbsent(key, value) != null) problems += Finding(IdRule.DUPLICATE_ID, listOf(key.toString()))
    }

    fun put(
        key: K,
        value: V,
    ) {
        values[key] = value
    }

    fun replace(
        key: K,
        value: V,
    ) {
        if (values.replace(key, value) == null) problems += unknown(key)
    }

    fun remove(key: K) {
        if (values.remove(key) == null) problems += unknown(key)
    }

    fun discard(key: K) {
        values.remove(key)
    }

    private fun unknown(key: K) = Finding(IdRule.UNKNOWN_ID, listOf(key.toString()))
}
