package xyz.robinjoon.flowbook.design.domain

private val invisibleKinds =
    setOf(
        CharCategory.CONTROL,
        CharCategory.FORMAT,
        CharCategory.SPACE_SEPARATOR,
        CharCategory.LINE_SEPARATOR,
        CharCategory.PARAGRAPH_SEPARATOR,
        CharCategory.NON_SPACING_MARK,
        CharCategory.UNASSIGNED,
        CharCategory.SURROGATE,
    )

// 글자로 분류되지만 화면에는 빈칸으로 나오는 문자. 한글 채움 문자 네 개와 빈 점자다.
private val blankLetters = setOf('\u115F', '\u1160', '\u3164', '\uFFA0', '\u2800')

/** 눈에 보이는 글자가 하나라도 있는지 본다. 폭 없는 공백이나 채움 문자만 적은 이유와 문구를 빈 것으로 다룬다. */
internal fun String.hasVisibleText(): Boolean =
    any { char -> char !in blankLetters && char.category !in invisibleKinds } || codePoints().anyMatch(::isVisibleBeyondBasicPlane)

private fun isVisibleBeyondBasicPlane(codePoint: Int): Boolean =
    Character.isSupplementaryCodePoint(codePoint) &&
        Character.getType(codePoint).toByte() !in
        setOf(Character.FORMAT, Character.UNASSIGNED, Character.NON_SPACING_MARK, Character.PRIVATE_USE)
