package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowContent
import xyz.robinjoon.flowbook.design.domain.flow.FlowId

interface FlowRepository {
    fun find(id: FlowId): Flow?

    /** 저장을 마칠 때까지 다른 요청이 같은 흐름을 고치지 못하게 한다. */
    fun lock(id: FlowId): Flow?

    fun contentAt(
        id: FlowId,
        version: Int,
    ): FlowContent? = contentsAt(id, setOf(version))[version]

    /** 없는 버전은 들어 있지 않다. */
    fun contentsAt(
        id: FlowId,
        versions: Set<Int>,
    ): Map<Int, FlowContent>

    /** 새 버전부터 최대 [limit]개를 본문 없이 준다. */
    fun versions(
        id: FlowId,
        limit: Int,
    ): List<FlowVersion>

    /** 흐름과 첫 버전을 함께 저장한다. 경로가 겹치면 TakenException을 던진다. */
    fun add(
        flow: Flow,
        revision: Revision,
    )

    /** 바뀐 내용과 새 버전을 함께 저장한다. */
    fun save(
        flow: Flow,
        revision: Revision,
    )

    /** 제목, 경로, 휴지통만 저장하고 버전은 만들지 않는다. 경로가 겹치면 TakenException을 던진다. */
    fun relabel(flow: Flow)
}
