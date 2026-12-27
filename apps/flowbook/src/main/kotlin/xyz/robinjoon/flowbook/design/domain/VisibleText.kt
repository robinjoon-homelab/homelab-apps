package xyz.robinjoon.flowbook.design.domain

import java.text.Normalizer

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

// 앞 글자의 모양만 고르거나 글자를 묶을 뿐 스스로는 보이지 않는 문자.
private val silentMarks = setOf(0x034F) + (0x180B..0x180F) + (0xFE00..0xFE0F) + (0xE0100..0xE01EF)
private val silentKinds = setOf(Character.CONTROL, Character.FORMAT, Character.UNASSIGNED)

/**
 * 두 글이 똑같아 보이는지 견줄 때 쓴다. 보이지 않는 문자와 앞뒤 공백을 빼고, 풀어쓴 글자를 모으고, 이어진 공백과 줄바꿈을
 * 하나로 본다. 브라우저도 그렇게 그린다.
 */
internal fun String.asSeen(): String {
    val visible = buildString { composed(this@asSeen).codePoints().filter { !isSilent(it) }.forEach(::appendCodePoint) }
    return visible.replace(blanks, " ").trim()
}

private val blanks = Regex("[\\s\\p{Z}]+")

private fun composed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

private fun isSilent(codePoint: Int): Boolean =
    codePoint in silentMarks ||
        (codePoint <= Char.MAX_VALUE.code && codePoint.toChar() in blankLetters) ||
        (Character.getType(codePoint).toByte() in silentKinds && !Character.isWhitespace(codePoint))
