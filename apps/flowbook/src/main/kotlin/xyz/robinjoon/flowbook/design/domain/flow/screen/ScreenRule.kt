package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Rule

/** 본문 저장을 거절하는 위반. [EXEMPTION_REPEATED]는 두 번째 화면까지는 경고로만 돌려준다. */
enum class ScreenRule : Rule {
    BODY_NOT_ALLOWED,
    SCREEN_BODY_MISSING,
    BODY_TOO_DEEP,
    EMPTY_BODY,
    SAME_AS_SCREEN,
    UNKNOWN_PART,
    UNKNOWN_INPUT,
    INPUT_MISMATCH,
    INPUT_MISSING,
    STATE_NOT_SUPPORTED,
    UNKNOWN_SLOT,
    ROLE_NOT_ACCEPTED,
    CONNECTION_MISSING,
    FOREIGN_TRANSITION,
    EXEMPTION_REASON_MISSING,
    EXEMPTION_REVIEW_MISSING,
    EXEMPTION_EMPTY,
    PIECE_INVALID,
    EXEMPTION_RATIO_EXCEEDED,
    EXEMPTION_REPEATED,
}
