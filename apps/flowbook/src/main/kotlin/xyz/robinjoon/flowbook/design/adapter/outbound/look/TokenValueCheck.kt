package xyz.robinjoon.flowbook.design.adapter.outbound.look

import com.helger.css.utils.CSSColorHelper
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind

/** 토큰의 값은 CSS 변수에 그대로 들어간다. 종류에 맞는 값만 받아 다른 선언을 만들거나 외부 주소를 부르지 못하게 한다. */
internal class TokenValueCheck(
    private val allowed: AllowedLook,
) {
    fun accepts(token: Token): Boolean {
        val pieces = CssValue.parse(token.value) ?: return false
        return when (token.kind) {
            TokenKind.COLOR -> {
                pieces.singleOrNull()?.let(::isTheme) == true
            }

            TokenKind.TEXT -> {
                isFont(token.value)
            }

            TokenKind.SPACE, TokenKind.RADIUS -> {
                pieces.all(::isLength)
            }

            TokenKind.SHADOW -> {
                pieces.all {
                    isLength(
                        it,
                    ) || isColor(it) || it.text == "," || it.text.lowercase() in setOf("inset", "none")
                }
            }
        }
    }

    // 밝을 때와 어두울 때의 색을 함께 적을 수 있다. 그 안에 다시 겹쳐 적을 수는 없다.
    private fun isTheme(piece: CssPiece): Boolean {
        if (piece !is CssPiece.Function || piece.name != THEME) return isColor(piece)
        return piece.arguments.size == 3 && piece.arguments[1].text == "," && isColor(piece.arguments[0]) && isColor(piece.arguments[2])
    }

    private fun isColor(piece: CssPiece): Boolean =
        when (piece) {
            is CssPiece.Color -> piece.text.length in setOf(4, 5, 7, 9)
            is CssPiece.Word -> CSSColorHelper.isColorValue(piece.text)
            is CssPiece.Function -> piece.name in allowed.tokenFunctions - THEME - CALC && piece.arguments.all(::isColorArgument)
            else -> false
        }

    private fun isColorArgument(piece: CssPiece): Boolean =
        when (piece) {
            is CssPiece.Number -> piece.unit in setOf("", "%", "deg", "turn")
            is CssPiece.Word -> true
            is CssPiece.Sign -> true
            is CssPiece.Function -> piece.name in allowed.tokenFunctions - THEME && piece.arguments.all(::isColorArgument)
            is CssPiece.Color -> isColor(piece)
            is CssPiece.Quoted -> false
        }

    private fun isLength(piece: CssPiece): Boolean =
        when (piece) {
            is CssPiece.Number -> piece.text.trimStart('+', '-').all { it == '0' || it == '.' } || piece.unit in allowed.units
            is CssPiece.Function -> isCalc(piece)
            else -> false
        }

    // 계산에는 길이와 수만 넣는다. 다른 함수를 받으면 외부 주소나 다른 토큰이 섞여 들어온다.
    private fun isCalc(piece: CssPiece): Boolean =
        when (piece) {
            is CssPiece.Number -> piece.unit.isEmpty() || piece.unit in allowed.units
            is CssPiece.Sign -> true
            is CssPiece.Function -> piece.name == CALC && piece.arguments.isNotEmpty() && piece.arguments.all(::isCalc)
            else -> false
        }

    // font 단축 속성에 그대로 넣을 수 있는 완전한 값: 굵기와 모양, 크기, 줄 높이, 글꼴 이름들.
    private fun isFont(value: String): Boolean = font.matches(value.trim())

    private companion object {
        const val THEME = "light-dark"
        const val CALC = "calc"
        const val WEIGHT = "(?:normal|italic|oblique|small-caps|bold|bolder|lighter|[1-9]\\d{0,2}|1000)"
        const val SIZE = "\\d*\\.?\\d+(?:px|em|rem|%)"
        const val LINE_HEIGHT = "\\d*\\.?\\d+(?:px|em|rem|%)?"

        // `-apple-system`처럼 하이픈으로 시작하는 이름도 있다.
        const val WORDS = "-?[A-Za-z][A-Za-z0-9-]*(?: -?[A-Za-z][A-Za-z0-9-]*)*"
        const val QUOTED = "[A-Za-z0-9 \\p{IsHangul}-]+"
        const val FAMILY = "(?:$WORDS|\"$QUOTED\"|'$QUOTED')"
        val font = Regex("(?:$WEIGHT +){0,4}$SIZE(?: */ *$LINE_HEIGHT)? +$FAMILY(?: *, *$FAMILY)*")
    }
}
