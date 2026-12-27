package xyz.robinjoon.flowbook.design.adapter.outbound.look

/** CSS 값 하나를 이루는 조각. */
internal sealed interface CssPiece {
    val text: String

    data class Word(
        override val text: String,
    ) : CssPiece

    /** [unit]은 소문자다. 단위가 없으면 비어 있다. */
    data class Number(
        override val text: String,
        val unit: String,
    ) : CssPiece {
        val amount: Double get() = text.dropLast(unit.length).toDouble()
    }

    data class Quoted(
        override val text: String,
    ) : CssPiece

    data class Color(
        override val text: String,
    ) : CssPiece

    data class Sign(
        override val text: String,
    ) : CssPiece

    data class Function(
        val name: String,
        val arguments: List<CssPiece>,
    ) : CssPiece {
        override val text: String get() = name

        /** `var(--이름)`이면 그 이름. 대체값이 있거나 다른 모양이면 null이다. */
        val token: String? get() =
            arguments
                .singleOrNull()
                ?.text
                ?.takeIf { name == "var" && it.startsWith("--") }
                ?.removePrefix("--")
    }
}

/**
 * CSS 값을 조각으로 나눈다. 모르는 문자가 하나라도 있으면 null이다.
 *
 * 역슬래시, 중괄호, 세미콜론, `<`, `!`, 주석은 아는 문자가 아니라서 값이 선언 밖으로 빠져나가지 못한다.
 */
internal object CssValue {
    private const val MAX_DEPTH = 8
    private val blank = Regex("[ \\t\\r\\n]+")
    private val number = Regex("([+-]?(?:\\d+\\.?\\d*|\\.\\d+))(%|[A-Za-z]*)")
    private val function = Regex("([A-Za-z][A-Za-z-]*)\\(")
    private val word = Regex("-{0,2}[A-Za-z_][A-Za-z0-9_-]*")
    private val quoted = Regex("\"[^\"\\\\<>{}\\r\\n]*\"|'[^'\\\\<>{}\\r\\n]*'")
    private val color = Regex("#[0-9A-Fa-f]{3,8}(?![0-9A-Za-z_-])")
    private val sign = Regex("[,/+*-]")

    /** 숫자는 값으로 견준다. `0`, `0.0`, `0%`는 같다. */
    fun same(
        value: String,
        other: String,
    ): Boolean {
        val (one, two) = listOf(value, other).map { parse(it)?.singleOrNull() ?: return false }
        return if (one is CssPiece.Number && two is CssPiece.Number) {
            one.amount == two.amount
        } else {
            one.text.equals(two.text, ignoreCase = true)
        }
    }

    fun parse(source: String): List<CssPiece>? = Reader(source).list(0)?.takeIf { it.isNotEmpty() }

    private class Reader(
        private val source: String,
    ) {
        private var at = 0

        // 함수 안에서는 닫는 괄호까지, 맨 바깥에서는 끝까지 읽는다.
        fun list(depth: Int): List<CssPiece>? {
            val pieces = mutableListOf<CssPiece>()
            while (true) {
                take(blank)
                if (at == source.length) return pieces.takeIf { depth == 0 }
                if (source[at] == ')') return pieces.takeIf { depth > 0 }.also { at++ }
                pieces += next(depth) ?: return null
            }
        }

        private fun next(depth: Int): CssPiece? {
            take(function)?.let { found -> return function(found.groupValues[1].lowercase(), depth) }
            take(number)?.let { return CssPiece.Number(it.value, it.groupValues[2].lowercase()) }
            take(word)?.let { return CssPiece.Word(it.value) }
            take(quoted)?.let { return CssPiece.Quoted(it.value) }
            take(color)?.let { return CssPiece.Color(it.value) }
            return take(sign)?.let { CssPiece.Sign(it.value) }
        }

        private fun function(
            name: String,
            depth: Int,
        ): CssPiece? = if (depth == MAX_DEPTH) null else list(depth + 1)?.let { CssPiece.Function(name, it) }

        private fun take(pattern: Regex): MatchResult? = pattern.matchAt(source, at)?.also { at = it.range.last + 1 }
    }
}

internal fun List<CssPiece>.flattened(): List<CssPiece> =
    flatMap {
        if (it is CssPiece.Function) listOf(it) + it.arguments.flattened() else listOf(it)
    }
