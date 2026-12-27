package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Rule

/** [DEFAULT_MISMATCH]와 [RESERVED_NAME]은 초안에서도 거절하고 나머지는 발행할 때만 거절한다. */
enum class KitRule : Rule {
    DEFAULT_MISMATCH,
    RESERVED_NAME,
    TOKEN_MISSING,
    PART_MISSING,
    LAYOUT_PART_MISSING,
    TOKEN_VALUE_MISSING,
    TOKEN_USAGE_MISSING,
    PART_NAME_MISSING,
    OPTIONS_MISSING,
    WHEN_TO_USE_MISSING,
    WHEN_NOT_TO_USE_MISSING,
    PART_STATE_MISSING,
}
