package xyz.robinjoon.flowbook.design.domain

import java.util.Collections

// 복사해서 호출자의 목록과 끊고, 읽기 전용으로 감싸 변경 가능한 타입으로 바꿔 쓰는 것도 막는다.
internal fun <T> Collection<T>.snapshot(): List<T> = Collections.unmodifiableList(toList())

internal fun <T> Set<T>.snapshot(): Set<T> = Collections.unmodifiableSet(LinkedHashSet(this))

internal fun <K, V> Map<K, V>.snapshot(): Map<K, V> = Collections.unmodifiableMap(LinkedHashMap(this))

internal fun <K, V : Any> Map<K, V?>.withoutNulls(): Map<K, V> = mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
