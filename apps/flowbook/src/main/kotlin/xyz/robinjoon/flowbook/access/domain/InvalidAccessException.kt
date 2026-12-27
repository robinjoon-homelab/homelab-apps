package xyz.robinjoon.flowbook.access.domain

open class InvalidAccessException(
    message: String,
) : IllegalArgumentException(message)
