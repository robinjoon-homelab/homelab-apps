package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import xyz.robinjoon.flowbook.design.domain.TakenException

private const val UNIQUE_VIOLATION = "23505"

/** 이름이 겹치는지 먼저 읽어 보면 동시에 들어온 요청을 놓친다. 데이터베이스의 제약으로 판정한다. */
internal fun <T> unlessTaken(
    field: String,
    save: () -> T,
): T =
    try {
        save()
    } catch (exception: ExposedSQLException) {
        throw if (exception.sqlState == UNIQUE_VIOLATION) TakenException(field, exception) else exception
    }
