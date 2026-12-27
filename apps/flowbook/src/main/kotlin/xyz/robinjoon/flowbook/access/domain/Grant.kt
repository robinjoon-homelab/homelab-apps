package xyz.robinjoon.flowbook.access.domain

import java.util.Collections
import java.util.UUID

/** 연결 하나에 준 권한. [spaces]가 null이면 앞으로 만들 스페이스까지 모두 포함한다. */
@ConsistentCopyVisibility
data class Grant private constructor(
    val permission: Permission,
    val spaces: Set<UUID>?,
) {
    init {
        if (spaces != null && spaces.isEmpty()) throw InvalidAccessException("select at least one space")
    }

    companion object {
        fun everywhere(permission: Permission): Grant = Grant(permission, null)

        fun within(
            permission: Permission,
            spaces: Set<UUID>,
        ): Grant = Grant(permission, Collections.unmodifiableSet(LinkedHashSet(spaces)))
    }
}
