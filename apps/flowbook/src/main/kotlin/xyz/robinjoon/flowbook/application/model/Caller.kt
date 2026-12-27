package xyz.robinjoon.flowbook.application.model

import java.util.UUID

enum class CallerKind { HUMAN, AGENT }

enum class CallerPermission { READ, COMMENT, EDIT }

/** 인증을 마친 요청자. [spaces]가 null이면 모든 스페이스를 다룰 수 있다. 연결 정보는 에이전트에게만 있다. */
data class Caller(
    val kind: CallerKind,
    val login: String,
    val permission: CallerPermission,
    val spaces: Set<UUID>? = null,
    val connection: UUID? = null,
    val client: String? = null,
)
