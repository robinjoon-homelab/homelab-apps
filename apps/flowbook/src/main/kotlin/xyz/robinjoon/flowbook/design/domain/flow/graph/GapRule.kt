package xyz.robinjoon.flowbook.design.domain.flow.graph

import xyz.robinjoon.flowbook.design.domain.Rule

/** 저장은 되지만 화면을 그리기 전에 채워야 하는 빈틈. */
enum class GapRule(
    val skippable: Boolean = false,
) : Rule {
    START_MISSING,
    END_MISSING,
    UNREACHABLE,
    NO_WAY_TO_END,
    TARGET_MISSING,
    USER_TRANSITION_WITHOUT_SCREEN,
    TOO_FEW_BRANCHES,
    OTHERWISE_MISSING,
    SUCCESS_MISSING,
    FAILURE_MISSING(skippable = true),
    LOADING_STATE_MISSING(skippable = true),
    EMPTY_STATE_MISSING(skippable = true),
    FAILED_STATE_MISSING(skippable = true),
    INPUT_ERROR_STATE_MISSING(skippable = true),
    SUBMITTING_STATE_MISSING(skippable = true),
    SUBMIT_FAILED_STATE_MISSING(skippable = true),
    CLOSE_MISSING(skippable = true),
}
