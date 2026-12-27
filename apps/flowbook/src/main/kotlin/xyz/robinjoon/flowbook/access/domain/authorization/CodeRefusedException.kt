package xyz.robinjoon.flowbook.access.domain.authorization

/** 인가 코드를 토큰으로 바꿀 수 없다. OAuth의 invalid_grant에 해당한다. */
class CodeRefusedException(
    message: String,
) : RuntimeException(message)
