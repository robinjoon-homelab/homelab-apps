package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.MarkupRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body

/** 화면을 적은 글이 틀린 곳. 줄과 칸은 1부터 센다. */
internal class MarkupException(
    val rule: MarkupRule,
    val line: Int,
    val column: Int,
) : RuntimeException("$rule at $line:$column")

/**
 * 화면을 적은 글을 태그로 나눈다.
 *
 * XML과 비슷하지만 `hidden`처럼 값 없는 속성과 여러 개의 맨 위 태그를 받아야 해서 XML 해석기를 쓰지 않는다. 태그, 속성,
 * 글자, 주석, 기본 문자 참조만 알기 때문에 DTD, 외부 엔티티, 처리 명령은 모르는 글로 보고 거절한다.
 */
internal class MarkupParser private constructor(
    private val source: String,
) {
    private class Open(
        val tag: String,
        val attributes: Map<String, String?>,
    ) {
        val children = mutableListOf<Markup>()
        val text = StringBuilder()

        fun close() = Markup(tag, attributes, children.toList(), text.trim().toString())
    }

    private val root = Open("", emptyMap())
    private val open = ArrayDeque(listOf(root))
    private var at = 0

    private fun parse(): List<Markup> {
        if (source.length > MAX_LENGTH) throw failure(MarkupRule.MARKUP_TOO_LONG, MAX_LENGTH)
        while (at < source.length) next()
        if (open.size > 1) throw broken()
        if (root.children.isEmpty()) throw failure(MarkupRule.MARKUP_EMPTY, 0)
        return root.children.toList()
    }

    private fun next() {
        when {
            source[at] != '<' -> text()
            source.startsWith("<!--", at) -> at = source.indexOf("-->", at + 4).also { if (it < 0) throw broken() } + 3
            source.startsWith("</", at) -> close()
            else -> open()
        }
    }

    private fun text() {
        val end = source.indexOf('<', at).let { if (it < 0) source.length else it }
        if (open.size == 1 && source.substring(at, end).isNotBlank()) throw broken()
        open.last().text.append(decoded(end))
    }

    private fun close() {
        val start = at
        at += 2
        val tag = name()
        blanks()
        expect('>')
        if (open.size == 1 || open.last().tag != tag) throw failure(MarkupRule.MARKUP_BROKEN, start)
        val closed = open.removeLast().close()
        open.last().children += closed
    }

    private fun open() {
        val start = at
        at++
        val tag = name()
        val attributes = attributes()
        val empty = source.startsWith("/>", at)
        if (empty) at++
        expect('>')
        if (tooDeep(tag)) throw failure(MarkupRule.MARKUP_TOO_DEEP, start)
        val element = Open(tag, attributes)
        if (empty) open.last().children += element.close() else open += element
    }

    // 자리를 나누는 slot은 본문의 깊이에 들지 않는다. 그래도 끝없이 겹쳐 적지는 못하게 한다.
    private fun tooDeep(tag: String): Boolean {
        val depth = open.count { it.tag != SLOT } - 1 + if (tag == SLOT) 0 else 1
        return depth > Body.MAX_DEPTH || open.size > 2 * Body.MAX_DEPTH
    }

    private fun attributes(): Map<String, String?> {
        val found = LinkedHashMap<String, String?>()
        while (true) {
            val separated = blanks()
            if (at >= source.length) throw broken()
            if (source[at] == '>' || source[at] == '/') return found
            val start = at
            val name = name()
            if (!separated || name in found) throw failure(MarkupRule.MARKUP_BROKEN, start)
            found[name] = value()
        }
    }

    private fun value(): String? {
        val start = at
        blanks()
        if (at >= source.length || source[at] != '=') {
            at = start
            return null
        }
        at++
        blanks()
        val quote = source.getOrNull(at)?.takeIf { it == '"' || it == '\'' } ?: throw broken()
        at++
        val end = source.indexOf(quote, at)
        val tag = source.indexOf('<', at)
        if (end < 0 || tag in at..end) throw broken()
        return decoded(end).also { at++ }
    }

    // 지금 자리부터 end까지 읽고 문자 참조를 푼다.
    private fun decoded(end: Int): String {
        val text = StringBuilder()
        while (at < end) {
            val char = source[at]
            if (char == '&') text.append(reference(end)) else text.append(char).also { at++ }
        }
        return text.toString()
    }

    private fun reference(end: Int): String {
        val stop = source.indexOf(';', at)
        if (stop < 0 || stop >= end || stop - at > MAX_REFERENCE) throw broken()
        val name = source.substring(at + 1, stop)
        val decoded = references[name] ?: numbered(name) ?: throw broken()
        at = stop + 1
        return decoded
    }

    private fun numbered(name: String): String? {
        val code = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else name.takeIf { it.startsWith("#") }?.drop(1)?.toIntOrNull()
        return code?.takeIf { Character.isValidCodePoint(it) && it >= ' '.code && it !in surrogates }?.let(Character::toString)
    }

    private fun name(): String {
        val start = at
        while (at < source.length && (source[at] == '-' || source[at] in 'a'..'z' || source[at] in 'A'..'Z' || source[at] in '0'..'9')) at++
        if (at == start) throw broken()
        return source.substring(start, at)
    }

    private fun blanks(): Boolean {
        val start = at
        while (at < source.length && source[at].isWhitespace()) at++
        return at > start
    }

    private fun expect(char: Char) {
        if (source.getOrNull(at) != char) throw broken()
        at++
    }

    private fun broken() = failure(MarkupRule.MARKUP_BROKEN, at)

    private fun failure(
        rule: MarkupRule,
        position: Int,
    ): MarkupException {
        val before = source.substring(0, position.coerceAtMost(source.length))
        return MarkupException(rule, before.count { it == '\n' } + 1, before.length - before.lastIndexOf('\n'))
    }

    companion object {
        const val MAX_LENGTH = 100_000
        private const val MAX_REFERENCE = 9
        private const val SLOT = "slot"
        private val surrogates = 0xD800..0xDFFF
        private val references = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")

        fun parse(source: String): List<Markup> = MarkupParser(source).parse()
    }
}
