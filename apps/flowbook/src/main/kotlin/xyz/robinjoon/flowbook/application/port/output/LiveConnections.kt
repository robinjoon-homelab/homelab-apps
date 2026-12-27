package xyz.robinjoon.flowbook.application.port.output

import java.util.UUID

/** 연결을 가진 쪽이 구현한다. 요청이 연결의 토큰 없이 와도 그 연결이 아직 통하는지 알 수 있게 한다. */
interface LiveConnections {
    /** 회수하거나 기간이 끝났거나 소유자가 바뀌었으면 거짓이다. */
    fun isLive(connection: UUID): Boolean
}
