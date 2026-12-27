package xyz.robinjoon.flowbook.design.domain.flow.screen

/** 예외의 조각은 웹이 값만 보고 그린다. 읽을 수 없는 값이면 그릴 수 없으므로 저장하기 전에 형식을 본다. */
internal object PieceFormat {
    private const val NUMBER = "\\d+(?:\\.\\d+)?"
    private val shapes = listOf("(?:circle|line)(?: +$NUMBER)?", "ellipse(?: +$NUMBER){0,2}", "rect(?: +$NUMBER){0,3}").map(::Regex)
    private val box = Regex("$NUMBER(?: +$NUMBER){0,2}")

    /** 이미지가 가리키는 첨부가 있는지는 저장소를 봐야 알 수 있어 여기서 보지 않는다. */
    fun accepts(piece: Piece): Boolean {
        val content = piece.content.trim()
        return when (piece.kind) {
            PieceKind.TEXT, PieceKind.IMAGE -> true
            PieceKind.ICON, PieceKind.VECTOR -> SvgPath(content).valid()
            PieceKind.SHAPE -> shapes.any { it.matches(content) }
            PieceKind.BOX -> box.matches(content)
        }
    }
}

/** SVG 경로의 `d` 값. 이동 명령으로 시작하고 명령마다 숫자의 개수가 맞아야 한다. */
private class SvgPath(
    private val source: String,
) {
    private var at = 0

    fun valid(): Boolean {
        if (source.firstOrNull()?.lowercaseChar() != 'm') return false
        while (at < source.length) {
            val count = counts[source[at].lowercaseChar()] ?: return false
            at++
            if (!arguments(count)) return false
        }
        return true
    }

    // 같은 명령을 되풀이할 때는 숫자만 이어 적을 수 있다.
    private fun arguments(count: Int): Boolean {
        skip()
        if (count == 0) return true
        var read = 0
        while (at < source.length && !source[at].isLetter()) {
            val pattern = if (count == ARC && read % ARC in flags) flag else number
            val found = pattern.matchAt(source, at) ?: return false
            at = found.range.last + 1
            read++
            skip()
        }
        return read > 0 && read % count == 0
    }

    private fun skip() {
        at = separators.matchAt(source, at)?.let { it.range.last + 1 } ?: at
    }

    private companion object {
        const val ARC = 7
        val counts = mapOf('m' to 2, 'l' to 2, 'h' to 1, 'v' to 1, 'c' to 6, 's' to 4, 'q' to 4, 't' to 2, 'a' to ARC, 'z' to 0)

        // 호를 그리는 명령의 네 번째와 다섯 번째 값은 0이나 1이고 붙여 적을 수 있다.
        val flags = setOf(3, 4)
        val flag = Regex("[01]")
        val number = Regex("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?")
        val separators = Regex("[\\s,]+")
    }
}
