package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Rule

/** 부품의 모양과 토큰 값을 받지 않는 까닭. [LOOK_MISSING]만 발행할 때 보고 나머지는 초안에서도 거절한다. */
enum class LookRule : Rule {
    LOOK_MISSING,
    LOOK_TOO_LONG,
    LOOK_BROKEN,
    ROOT_NOT_SINGLE,
    TAG_NOT_ALLOWED,
    ATTRIBUTE_NOT_ALLOWED,
    SELECTOR_NOT_ALLOWED,
    PROPERTY_NOT_ALLOWED,
    VALUE_NOT_ALLOWED,

    /** 부품이 늘 보이지 않게 된다. */
    HOST_HIDDEN,
    LOOK_TOKEN_UNKNOWN,
    LOOK_INPUT_UNKNOWN,
    LOOK_SLOT_UNKNOWN,
    LOOK_SLOT_MISSING,
    TOKEN_VALUE_INVALID,
}
