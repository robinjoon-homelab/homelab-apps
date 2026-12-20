package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.drawText

private val symbols = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ϵ",
    "theta" to "θ", "lambda" to "λ", "mu" to "μ", "pi" to "π", "rho" to "ρ",
    "sigma" to "σ", "tau" to "τ", "phi" to "ϕ", "omega" to "ω", "Delta" to "Δ",
    "Gamma" to "Γ", "Omega" to "Ω", "Sigma" to "Σ", "infty" to "∞", "partial" to "∂",
    "sum" to "∑", "prod" to "∏", "int" to "∫", "nabla" to "∇", "cdot" to "·",
    "times" to "×", "div" to "÷", "pm" to "±", "le" to "≤", "leq" to "≤",
    "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠", "approx" to "≈",
    "to" to "→", "rightarrow" to "→", "Rightarrow" to "⇒", "in" to "∈",
    "forall" to "∀", "exists" to "∃", "ldots" to "…", "cdots" to "⋯",
    "quad" to " ", "," to " ", " " to " ", "%" to "%", "{" to "{", "}" to "}",
)

private class Term(val w: Float, val up: Float, val down: Float, val draw: (Float, Float) -> Unit)

internal fun Drawing.formula(source: String) {
    val input = source.trim().removeSurrounding("$$").removeSurrounding("$")
    val term = Formula(this, input).row(20f, 0)
    width = term.w + 16
    height = term.up + term.down + 16
    term.draw(8f, 8 + term.up)
}

private class Formula(val drawing: Drawing, val input: String) {
    private var pos = 0
    private fun errorAt(reason: String): Nothing = throw Syntax(input.take(pos).count { it == '\n' } + 1, reason)
    private fun peek(): Char? {
        while (input.getOrNull(pos)?.isWhitespace() == true) pos++
        return input.getOrNull(pos)
    }

    fun row(size: Float, depth: Int): Term {
        val parts = mutableListOf<Term>()
        while (peek() != null && peek() != '}') {
            val base = atom(size, depth)
            var upper: Term? = null
            var lower: Term? = null
            while (peek() == '^' || peek() == '_') {
                val high = input[pos++] == '^'
                val script = atom(maxOf(8f, size * .72f), depth + 1)
                if (high && upper == null) upper = script
                else if (!high && lower == null) lower = script
                else errorAt("첨자가 중복되었습니다.")
            }
            parts += scripts(base, upper, lower, size)
        }
        if (depth == 0 && peek() != null) errorAt("여는 중괄호가 필요합니다.")
        if (depth > 0 && peek() == null) errorAt("닫는 중괄호가 필요합니다.")
        if (depth > 0) pos++
        val width = parts.sumOf { it.w.toDouble() }.toFloat()
        return Term(width, parts.maxOfOrNull { it.up } ?: 0f, parts.maxOfOrNull { it.down } ?: 0f) { x, y ->
            var left = x
            for (part in parts) {
                part.draw(left, y)
                left += part.w
            }
        }
    }

    private fun scripts(base: Term, top: Term?, bottom: Term?, size: Float): Term {
        if (top == null && bottom == null) return base
        val rise = maxOf(size * .55f, base.up * .75f)
        val drop = maxOf(size * .32f, base.down)
        return Term(
            base.w + maxOf(top?.w ?: 0f, bottom?.w ?: 0f),
            maxOf(base.up, rise + (top?.up ?: 0f)),
            maxOf(base.down, drop + (bottom?.down ?: 0f)),
        ) { x, y ->
            base.draw(x, y)
            top?.draw?.invoke(x + base.w, y - rise)
            bottom?.draw?.invoke(x + base.w, y + drop)
        }
    }

    private fun glyph(s: String, size: Float, italic: Boolean = false): Term {
        val t = drawing.measure(s, size, italic)
        val pad = if (s in listOf("=", "+", "−", "×", "≤", "≥", "→")) size * .18f else 0f
        return Term(t.size.width + pad * 2, t.firstBaseline, t.size.height - t.firstBaseline) { x, y ->
            drawing.marks += { drawText(t, drawing.ink.text, Offset(x + pad, y - t.firstBaseline)) }
        }
    }

    private fun atom(size: Float, depth: Int): Term {
        if (depth > 32 || pos > 2048) errorAt("수식이 너무 복잡합니다.")
        val c = peek() ?: errorAt("수식 항이 필요합니다.")
        pos++
        if (c == '{') return row(size, depth + 1)
        if (c in "}^_") errorAt("수식 항이 필요합니다.")
        if (c != '\\') return glyph(if (c == '-') "−" else c.toString(), size, c.isLetter())
        val start = pos
        while (input.getOrNull(pos)?.isLetter() == true) pos++
        if (pos == start && pos < input.length) pos++
        val cmd = input.substring(start, pos)
        return when (cmd) {
            "frac", "dfrac", "tfrac" -> {
                val f = maxOf(9f, if (cmd == "tfrac" || depth > 0) size * .8f else size)
                val a = atom(f, depth + 1)
                val b = atom(f, depth + 1)
                val w = maxOf(a.w, b.w) + 8
                val axis = size * .24f
                Term(w, a.up + a.down + axis + 3, b.up + b.down - axis + 3) { x, y ->
                    a.draw(x + (w - a.w) / 2, y - axis - a.down - 3)
                    b.draw(x + (w - b.w) / 2, y - axis + b.up + 3)
                    drawing.line(Offset(x + 1, y - axis), Offset(x + w - 1, y - axis), weight = 1f)
                }
            }
            "sqrt" -> {
                val a = atom(size, depth + 1)
                Term(a.w + 18, a.up + 3, a.down) { x, y ->
                    val points = listOf(Offset(x, y - 5), Offset(x + 4, y - 7), Offset(x + 8, y + a.down - 2),
                        Offset(x + 15, y - a.up - 2), Offset(x + 18 + a.w, y - a.up - 2))
                    points.zipWithNext().forEach { (p, q) -> drawing.line(p, q) }
                    a.draw(x + 17, y)
                }
            }
            "left", "right" -> atom(size, depth + 1)
            "text", "mathrm" -> {
                val end = input.indexOf('}', pos)
                if (peek() != '{' || end <= pos) errorAt("텍스트를 중괄호로 감싸세요.")
                val text = input.substring(pos + 1, end)
                pos = end + 1
                glyph(text, size)
            }
            "sin", "cos", "tan", "log", "ln", "lim", "exp", "max", "min" -> glyph(cmd, size)
            "sum", "prod", "int" -> glyph(symbols.getValue(cmd), size * 1.45f)
            else -> glyph(symbols[cmd] ?: errorAt("지원하지 않는 수식 명령 \\$cmd"), size)
        }
    }
}
