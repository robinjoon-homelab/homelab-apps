package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.Rule

/** 부품의 모양과 토큰 값을 받지 않는 까닭. 맨 앞의 셋만 발행할 때 보고 나머지는 초안에서도 거절한다. */
enum class LookRule : Rule {
    LOOK_MISSING,

    /** 선언한 입력값이 모양에 한 번도 나오지 않아 값을 바꿔도 똑같이 보인다. */
    LOOK_INPUT_UNSEEN,

    /** 갖췄다고 선언한 상태를 그리는 스타일이 없어 기본 상태와 똑같이 보인다. */
    LOOK_STATE_UNSEEN,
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

    /** 토큰이 있지만 종류가 달라 브라우저가 선언을 버린다. */
    LOOK_TOKEN_KIND,

    /** 글자 토큰은 크기와 굵기까지 담은 값이라 `font`에만 넣을 수 있다. */
    FONT_ONLY,
    LOOK_INPUT_UNKNOWN,
    LOOK_SLOT_UNKNOWN,
    LOOK_SLOT_MISSING,
    TOKEN_VALUE_INVALID,
}
