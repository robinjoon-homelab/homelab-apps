package xyz.robinjoon.flowbook.design.adapter.outbound.look

import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind

/** 허용 목록의 값 종류마다 정해진 뜻대로 값을 검사한다. 어긴 규칙과 문제가 된 글자를 준다. */
internal class CssValueCheck(
    private val allowed: AllowedLook,
    private val tokens: Map<String, TokenKind>,
) {
    fun problem(
        property: String,
        kind: PropertyKind,
        value: String,
    ): Pair<LookRule, String>? {
        val pieces = CssValue.parse(value) ?: return LookRule.VALUE_NOT_ALLOWED to value
        misused(property, kind, value, pieces)?.let { return it }
        val fits =
            when (kind) {
                PropertyKind.ANY -> pieces.all(::common)
                PropertyKind.KEYWORD -> pieces.singleOrNull()?.text in allowed.keywordsOf(property)
                PropertyKind.FONT -> isInherit(pieces) || (pieces.size == 1 && isToken(pieces[0]))
                PropertyKind.COLOR -> pieces.all(::isColor)
                PropertyKind.LINE -> pieces.all(::isLine)
                PropertyKind.SHADOW -> pieces.size == 1 && (isToken(pieces[0]) || isWord(pieces[0], setOf("none")))
                PropertyKind.STRING -> pieces.size == 1 && pieces[0] is CssPiece.Quoted
            }
        return if (fits) null else LookRule.VALUE_NOT_ALLOWED to value
    }

    private fun misused(
        property: String,
        kind: PropertyKind,
        value: String,
        pieces: List<CssPiece>,
    ): Pair<LookRule, String>? {
        val unknown = unknownToken(value)
        val misplaced = misplacedToken(value, kindsFor.getValue(kind))
        return when {
            unknown != null -> LookRule.LOOK_TOKEN_UNKNOWN to unknown
            kind == PropertyKind.FONT && property != FONT && !isInherit(pieces) -> LookRule.FONT_ONLY to property
            misplaced != null -> LookRule.LOOK_TOKEN_KIND to misplaced
            else -> null
        }
    }

    /** SVG의 `fill`과 `stroke`. */
    fun isSvgColor(value: String): Boolean = CssValue.parse(value)?.singleOrNull()?.let { isColor(it) || isWord(it, setOf("none")) } == true

    /** 브라우저는 종류가 다른 토큰을 넣은 선언을 버린다. 검사를 통과하고도 화면에 반영되지 않는다. */
    fun misplacedToken(
        value: String,
        kinds: Set<TokenKind>,
    ): String? = tokensIn(value).firstOrNull { it in tokens && tokens[it] !in kinds }

    private fun isInherit(pieces: List<CssPiece>): Boolean = pieces.size == 1 && isWord(pieces[0], setOf("inherit"))

    private fun tokensIn(value: String): List<String> =
        CssValue
            .parse(value)
            .orEmpty()
            .flattened()
            .filterIsInstance<CssPiece.Function>()
            .mapNotNull { it.token }

    fun unknownToken(value: String): String? = tokensIn(value).firstOrNull { it !in tokens }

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

    private companion object {
        const val FONT = "font"
        private val lengths = setOf(TokenKind.SPACE, TokenKind.RADIUS)
        val kindsFor =
            mapOf(
                PropertyKind.ANY to lengths,
                PropertyKind.KEYWORD to emptySet(),
                PropertyKind.FONT to setOf(TokenKind.TEXT),
                PropertyKind.COLOR to setOf(TokenKind.COLOR),
                PropertyKind.LINE to setOf(TokenKind.COLOR),
                PropertyKind.SHADOW to setOf(TokenKind.SHADOW),
                PropertyKind.STRING to emptySet(),
            )
    }
}
