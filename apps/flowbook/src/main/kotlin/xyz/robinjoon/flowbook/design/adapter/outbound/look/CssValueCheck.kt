package xyz.robinjoon.flowbook.design.adapter.outbound.look

import xyz.robinjoon.flowbook.design.domain.kit.LookRule

/** 허용 목록의 값 종류마다 정해진 뜻대로 값을 검사한다. 어긴 규칙과 문제가 된 글자를 준다. */
internal class CssValueCheck(
    private val allowed: AllowedLook,
    private val tokens: Set<String>,
) {
    fun problem(
        property: String,
        kind: PropertyKind,
        value: String,
    ): Pair<LookRule, String>? {
        val pieces = CssValue.parse(value) ?: return LookRule.VALUE_NOT_ALLOWED to value
        val unknown =
            pieces
                .flattened()
                .filterIsInstance<CssPiece.Function>()
                .mapNotNull { it.token }
                .firstOrNull { it !in tokens }
        if (unknown != null) return LookRule.LOOK_TOKEN_UNKNOWN to unknown
        val fits =
            when (kind) {
                PropertyKind.ANY -> pieces.all(::common)
                PropertyKind.KEYWORD -> pieces.singleOrNull()?.text in allowed.keywordsOf(property)
                PropertyKind.FONT -> pieces.size == 1 && (isToken(pieces[0]) || isWord(pieces[0], setOf("inherit")))
                PropertyKind.COLOR -> pieces.all(::isColor)
                PropertyKind.LINE -> pieces.all(::isLine)
                PropertyKind.SHADOW -> pieces.size == 1 && (isToken(pieces[0]) || isWord(pieces[0], setOf("none")))
                PropertyKind.STRING -> pieces.size == 1 && pieces[0] is CssPiece.Quoted
            }
        return if (fits) null else LookRule.VALUE_NOT_ALLOWED to value
    }

    /** SVG의 `fill`과 `stroke`. */
    fun isSvgColor(value: String): Boolean = CssValue.parse(value)?.singleOrNull()?.let { isColor(it) || isWord(it, setOf("none")) } == true

    fun unknownToken(value: String): String? =
        CssValue
            .parse(value)
            .orEmpty()
            .flattened()
            .filterIsInstance<CssPiece.Function>()
            .mapNotNull { it.token }
            .firstOrNull { it !in tokens }

    private fun common(piece: CssPiece): Boolean =
        when (piece) {
            is CssPiece.Word -> {
                !piece.text.startsWith("--")
            }

            is CssPiece.Number -> {
                piece.unit.isEmpty() || piece.unit in allowed.units
            }

            is CssPiece.Function -> {
                isToken(piece) ||
                    (piece.name != "var" && piece.name in allowed.functions && piece.arguments.all(::common))
            }

            is CssPiece.Sign -> {
                true
            }

            is CssPiece.Quoted, is CssPiece.Color -> {
                false
            }
        }

    private fun isLine(piece: CssPiece): Boolean = isColor(piece) || isWord(piece, allowed.lineKeywords) || isLength(piece)

    private fun isLength(piece: CssPiece): Boolean = piece is CssPiece.Number && (piece.unit in allowed.units || piece.amount == 0.0)

    private fun isColor(piece: CssPiece): Boolean = isToken(piece) || isWord(piece, allowed.colorKeywords)

    private fun isToken(piece: CssPiece): Boolean = piece is CssPiece.Function && piece.token != null

    private fun isWord(
        piece: CssPiece,
        words: Set<String>,
    ): Boolean = piece is CssPiece.Word && piece.text.lowercase() in words
}
