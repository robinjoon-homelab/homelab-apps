package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.application.model.Caller

interface AgentCallerUseCase {
    /** 토큰을 모르거나 토큰 또는 연결이 끝났으면 null이다. */
    fun callerFor(token: String): Caller?
}
