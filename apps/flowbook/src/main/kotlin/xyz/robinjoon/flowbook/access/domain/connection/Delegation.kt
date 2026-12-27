package xyz.robinjoon.flowbook.access.domain.connection

import xyz.robinjoon.flowbook.access.domain.Grant

/** 누가 어떤 클라이언트에게 무엇을 맡겼는지. 연결이 끝날 때까지 바뀌지 않는다. */
data class Delegation(
    val login: String,
    val client: ClientRef,
    val grant: Grant,
)
