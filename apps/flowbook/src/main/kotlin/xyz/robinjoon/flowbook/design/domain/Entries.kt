package xyz.robinjoon.flowbook.design.domain

/** 한 번에 보낸 변경을 차례로 적용한다. 있던 자리를 지키려고 넣은 순서를 유지한다. */
internal class Entries<K : Any, V : Any>(
    initial: Map<K, V>,
) {
    private val values = LinkedHashMap(initial)
    private val written = mutableSetOf<K>()
    private val problems = mutableListOf<Finding>()

    val current: Map<K, V> get() = values.snapshot()
    val findings: List<Finding> get() = problems.toList()

    operator fun get(key: K): V? = values[key]

    /** 있으면 바꾸고 없으면 더한다. 한 번에 같은 ID를 두 번 보내면 하나가 조용히 사라지므로 겹쳤다고 알린다. */
    fun put(
        key: K,
        value: V,
    ) {
        if (written.add(key)) values[key] = value else problems += Finding(IdRule.DUPLICATE_ID, listOf(key.toString()))
    }

    fun overwrite(
        key: K,
        value: V,
    ) {
        values[key] = value
    }

    fun remove(key: K) {
        if (values.remove(key) == null) problems += Finding(IdRule.UNKNOWN_ID, listOf(key.toString()))
    }

    fun discard(key: K) {
        values.remove(key)
    }
}
