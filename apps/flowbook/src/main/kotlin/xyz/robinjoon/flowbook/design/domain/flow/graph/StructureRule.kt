package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Rule

/** 그래프로 읽거나 가리킬 수 없어 설계 중에도 저장하지 않는 오류. */
enum class StructureRule : Rule {
    STATE_WITHOUT_SCREEN,
    TRANSITION_FROM_END,
    NAME_MISSING,
}
