package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.application.model.FlowListQuery
import xyz.robinjoon.flowbook.design.application.model.FlowRow

/** 본문을 읽지 않고 흐름 목록만 만든다. */
interface FlowListStore {
    /** 경로 순서로 최대 [FlowListQuery.limit]개를 준다. */
    fun list(query: FlowListQuery): List<FlowRow>
}
