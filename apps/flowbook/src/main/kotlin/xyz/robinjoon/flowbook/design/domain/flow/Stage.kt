package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Rule

/** 저장하지 않고 흐름의 내용에서 계산한다. */
enum class Stage {
    DESIGN,
    SCREENS,
    COMPLETE,
}

enum class StageRule : Rule {
    KIT_MISSING,
    ROLE_MISSING,
    BODY_MISSING,
    TRANSITION_NOT_CONNECTED,
}
