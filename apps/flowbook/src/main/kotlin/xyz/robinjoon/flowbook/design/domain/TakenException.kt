package xyz.robinjoon.flowbook.design.domain

/** 스페이스의 slug나 흐름의 경로를 이미 다른 것이 쓴다. */
class TakenException(
    val field: String,
    cause: Throwable,
) : RuntimeException("$field is taken", cause)
