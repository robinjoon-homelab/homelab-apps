package xyz.robinjoon.flowbook.design.domain

/** 한 번 저장한 내용이 판정이나 화면을 붙잡지 못하게 막는 한도. 값에 그 한도를 넣는다. */
enum class LimitRule : Rule {
    TOO_MANY_NODES,
    TOO_MANY_ELEMENTS,
    TOO_MANY_CHANGES,
    TOO_LONG,
}

/** 이름과 목록에 나오는 짧은 글. */
internal const val MAX_NAME = 100

/** 목적, 이유, 조건처럼 한두 문장으로 적는 글. */
internal const val MAX_NOTE = 500

/** 화면에 나오는 글자 입력값. */
internal const val MAX_TEXT = 5_000

internal fun tooLong(
    target: List<String>,
    text: String?,
    limit: Int,
): Finding? = if (text == null || text.length <= limit) null else Finding(LimitRule.TOO_LONG, target, listOf("$limit"))
