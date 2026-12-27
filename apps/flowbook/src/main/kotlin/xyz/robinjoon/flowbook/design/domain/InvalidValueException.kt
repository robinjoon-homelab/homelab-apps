package xyz.robinjoon.flowbook.design.domain

/** 이름이나 경로처럼 한 칸짜리 값이 형식에 맞지 않는다. 입력 원문은 메시지에 담지 않는다. */
class InvalidValueException(
    val field: String,
) : IllegalArgumentException("$field is not valid")
