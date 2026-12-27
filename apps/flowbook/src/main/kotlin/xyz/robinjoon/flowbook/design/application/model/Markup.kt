package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.Rule

/** 화면을 적은 글을 태그 단위로 나눈 것. 태그가 어느 부품인지는 아직 모른다. 값 없이 이름만 적은 속성은 값이 null이다. */
data class Markup(
    val tag: String,
    val attributes: Map<String, String?> = emptyMap(),
    val children: List<Markup> = emptyList(),
    val text: String = "",
) {
    /** 자식까지 모두 펼친 목록. */
    fun flattened(): List<Markup> = listOf(this) + children.flatMap(Markup::flattened)
}

/** 화면을 적은 글을 부품으로 옮기지 못한 까닭. */
enum class MarkupRule : Rule {
    MARKUP_BROKEN,
    MARKUP_TOO_LONG,
    MARKUP_TOO_DEEP,
    MARKUP_EMPTY,
    TEXT_NOT_ALLOWED,
    SLOT_NAME_NEEDED,
    UNKNOWN_ATTRIBUTE,
    UNKNOWN_PIECE,
}
