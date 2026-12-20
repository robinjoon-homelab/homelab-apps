package xyz.robinjoon.agentdocs.client.editor

/**
 * GFM inline markdown <-> [RichText], ported from the web's `domain/document/inline.ts` so both
 * clients read and write the same bytes. Subset: `**bold**`, `*italic*`, `~~strike~~`, `` `code` ``,
 * `[text](url)`, `<br>`, backslash escapes. `_` is never emphasis and `$...$` math stays literal.
 */
object InlineMarkdown {
    private const val BOLD = Marks.BOLD
    private const val ITALIC = Marks.ITALIC
    private const val STRIKE = Marks.STRIKE
    private const val CODE = Marks.CODE
    private const val BREAK = RichText.BREAK
    private val BR_TAG = Regex("^<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val DELIMITER_MARKS = intArrayOf(STRIKE, BOLD, ITALIC)

    fun parse(markdown: String): RichText = parseWithin(markdown, inLink = false)

    /** What the reader sees: markup removed, `<br>` as `\n`. */
    fun plainText(markdown: String): String = parse(markdown).text

    /** Canonical markdown; minimal escaping unless that would read back differently. */
    fun serialize(text: RichText): String {
        val normalized = normalize(text)
        val minimal = serializeWith(normalized, full = false)
        if (parse(minimal) == normalized) return minimal
        return serializeWith(normalized, full = true)
    }

    /** Keeps the stored markdown when what the reader sees did not change, so untouched text round-trips byte for byte. */
    fun serializePreserving(text: RichText, original: String?): String {
        if (original != null && parse(original) == normalize(text)) return original
        return serialize(text)
    }

    /** Markdown for a copied slice: like [serialize] but keeps the selection's edge whitespace. */
    fun serializeKeepingEdges(text: RichText): String {
        val markdown = serialize(text)
        val leading = edgeWhitespace(text, start = true)
        return if (markdown.isEmpty()) leading else leading + markdown + edgeWhitespace(text, start = false)
    }

    private fun edgeWhitespace(text: RichText, start: Boolean): String {
        val out = StringBuilder()
        val indices = if (start) 0 until text.length else (text.length - 1) downTo 0
        for (index in indices) {
            val ch = text.text[index]
            if (ch == BREAK) {
                if (start) out.append("<br>") else out.insert(0, "<br>")
                continue
            }
            if (text.bitsAt(index) and CODE != 0 || !isSpace(ch)) break
            if (start) out.append(ch) else out.insert(0, ch)
        }
        return out.toString()
    }

    /** Trimmed, emphasis not starting or ending on whitespace: the form that is saved. */
    fun normalize(text: RichText): RichText {
        var start = 0
        var end = text.length
        while (start < end && trimmable(text, start)) start++
        while (end > start && trimmable(text, end - 1)) end--
        var result = text.slice(start, end)
        for (mark in DELIMITER_MARKS) result = shedEdgeWhitespace(result, mark)
        return result
    }

    private fun trimmable(text: RichText, index: Int): Boolean {
        val ch = text.text[index]
        return (ch == BREAK || isSpace(ch)) && text.bitsAt(index) and CODE == 0
    }

    private fun shedEdgeWhitespace(text: RichText, mark: Int): RichText {
        var result = text
        var index = 0
        while (index < result.length) {
            if (result.bitsAt(index) and mark == 0) {
                index++
                continue
            }
            var end = index
            while (end < result.length && result.bitsAt(end) and mark != 0) end++
            var left = index
            while (left < end && isSpace(result.text[left])) {
                result = result.withMark(left, left + 1, mark, on = false)
                left++
            }
            var right = end - 1
            while (right >= left && isSpace(result.text[right])) {
                result = result.withMark(right, right + 1, mark, on = false)
                right--
            }
            index = end
        }
        return result
    }

    /* Parser ------------------------------------------------------------------------------------ */

    private sealed class Node {
        var bits = 0
    }

    private class TextNode(val text: String) : Node()

    private class CodeNode(val text: String) : Node()

    private class BreakNode : Node()

    private class LinkNode(val href: String, val children: RichText) : Node()

    private class Delim(
        val ch: Char,
        var remaining: Int,
        val length: Int,
        val canOpen: Boolean,
        val canClose: Boolean,
    ) : Node()

    private class Scan(val node: Node, val next: Int)

    internal fun isSpace(ch: Char?): Boolean = ch == null || ch.isWhitespace() || ch == '﻿'

    internal fun isAsciiPunctuation(ch: Char?): Boolean =
        ch != null && (ch in '!'..'/' || ch in ':'..'@' || ch in '['..'`' || ch in '{'..'~')

    private fun runLength(source: String, start: Int, ch: Char): Int {
        var end = start
        while (end < source.length && source[end] == ch) end++
        return end - start
    }

    private fun findCodeClose(source: String, from: Int, length: Int): Int {
        var index = source.indexOf('`', from)
        while (index != -1) {
            val run = runLength(source, index, '`')
            if (run == length) return index
            index = source.indexOf('`', index + run)
        }
        return -1
    }

    private fun normalizeCodeContent(raw: String): String {
        val content = raw.replace('\n', ' ')
        if (content.length >= 2 && content.startsWith(' ') && content.endsWith(' ') && content.trim().isNotEmpty()) {
            return content.substring(1, content.length - 1)
        }
        return content
    }

    private fun findLinkTextEnd(source: String, open: Int): Int {
        var depth = 0
        var index = open
        while (index < source.length) {
            val ch = source[index]
            if (ch == '\\' && isAsciiPunctuation(source.getOrNull(index + 1))) {
                index += 2
                continue
            }
            if (ch == '`') {
                val run = runLength(source, index, '`')
                val close = findCodeClose(source, index + run, run)
                index = if (close == -1) index + run else close + run
                continue
            }
            if (ch == '[') depth++
            if (ch == ']') {
                depth--
                if (depth == 0) return index
            }
            index++
        }
        return -1
    }

    private fun unescapePunctuation(text: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (ch == '\\' && isAsciiPunctuation(text.getOrNull(index + 1))) {
                out.append(text[index + 1])
                index += 2
            } else {
                out.append(ch)
                index++
            }
        }
        return out.toString()
    }

    private class Destination(val href: String, val end: Int)

    private fun parseDestination(source: String, open: Int): Destination? {
        if (source.getOrNull(open) != '(') return null
        var index = open + 1
        if (source.getOrNull(index) == '<') {
            val close = source.indexOf('>', index + 1)
            if (close == -1 || source.getOrNull(close + 1) != ')') return null
            val raw = source.substring(index + 1, close)
            val stripped = raw.replace("\\<", "").replace("\\>", "")
            if (stripped.contains('<') || stripped.contains('\n')) return null
            return Destination(unescapePunctuation(raw), close + 2)
        }
        var depth = 0
        val start = index
        while (index < source.length) {
            val ch = source[index]
            if (ch == '\\' && isAsciiPunctuation(source.getOrNull(index + 1))) {
                index += 2
                continue
            }
            if (ch.isWhitespace()) return null
            if (ch == '(') depth++
            if (ch == ')') {
                if (depth == 0) return Destination(unescapePunctuation(source.substring(start, index)), index + 1)
                depth--
            }
            index++
        }
        return null
    }

    private fun scanAt(source: String, index: Int, inLink: Boolean): Scan? {
        val ch = source[index]
        if (ch == '$') {
            val math = MathSpan.at(source, index)
            if (math != null) return Scan(TextNode(source.substring(index, math.to)), math.to)
        }
        when (ch) {
            '\\' -> {
                val next = source.getOrNull(index + 1)
                return if (isAsciiPunctuation(next)) Scan(TextNode(next.toString()), index + 2) else Scan(TextNode("\\"), index + 1)
            }
            '`' -> {
                val run = runLength(source, index, '`')
                val close = findCodeClose(source, index + run, run)
                if (close == -1) return Scan(TextNode("`".repeat(run)), index + run)
                return Scan(CodeNode(normalizeCodeContent(source.substring(index + run, close))), close + run)
            }
            '*', '~' -> {
                val length = runLength(source, index, ch)
                if (ch == '~' && length != 2) return Scan(TextNode("~".repeat(length)), index + length)
                val before = if (index == 0) null else source[index - 1]
                val after = source.getOrNull(index + length)
                return Scan(Delim(ch, length, length, !isSpace(after), !isSpace(before)), index + length)
            }
            '\n' -> return Scan(BreakNode(), index + 1)
            '<' -> {
                val match = BR_TAG.find(source.substring(index)) ?: return null
                return Scan(BreakNode(), index + match.value.length)
            }
            '[' -> {
                if (inLink) return null
                val textEnd = findLinkTextEnd(source, index)
                if (textEnd == -1) return null
                val destination = parseDestination(source, textEnd + 1) ?: return null
                val children = parseWithin(source.substring(index + 1, textEnd), inLink = true)
                return Scan(LinkNode(destination.href, children), destination.end)
            }
        }
        return null
    }

    private fun tokenize(source: String, inLink: Boolean): MutableList<Node> {
        val nodes = mutableListOf<Node>()
        val text = StringBuilder()
        var index = 0
        while (index < source.length) {
            val scan = scanAt(source, index, inLink)
            if (scan == null) {
                text.append(source[index])
                index++
                continue
            }
            if (text.isNotEmpty()) nodes += TextNode(text.toString())
            text.clear()
            nodes += scan.node
            index = scan.next
        }
        if (text.isNotEmpty()) nodes += TextNode(text.toString())
        return nodes
    }

    private fun canPair(opener: Delim, closer: Delim): Boolean {
        if (opener.ch != closer.ch || opener.remaining == 0) return false
        if (opener.ch == '~') return opener.remaining == 2 && closer.remaining == 2
        if (opener.canClose || closer.canOpen) {
            val sum = opener.length + closer.length
            if (sum % 3 == 0 && !(opener.length % 3 == 0 && closer.length % 3 == 0)) return false
        }
        return true
    }

    private fun matchCloser(nodes: List<Node>, stack: MutableList<Int>, closerIndex: Int) {
        val closer = nodes[closerIndex] as Delim
        while (closer.remaining > 0) {
            var position = stack.size - 1
            while (position >= 0 && !canPair(nodes[stack[position]] as Delim, closer)) position--
            if (position < 0) return
            val openerIndex = stack[position]
            val opener = nodes[openerIndex] as Delim
            val use = if (closer.ch == '~') 2 else if (opener.remaining >= 2 && closer.remaining >= 2) 2 else 1
            val bit = if (closer.ch == '~') STRIKE else if (use == 2) BOLD else ITALIC
            for (index in openerIndex + 1 until closerIndex) nodes[index].bits = nodes[index].bits or bit
            opener.remaining -= use
            closer.remaining -= use
            val keep = if (opener.remaining == 0) position else position + 1
            while (stack.size > keep) stack.removeAt(stack.size - 1)
        }
    }

    private fun processEmphasis(nodes: List<Node>) {
        val stack = mutableListOf<Int>()
        nodes.forEachIndexed { index, node ->
            if (node !is Delim) return@forEachIndexed
            if (node.canClose) matchCloser(nodes, stack, index)
            if (node.remaining > 0 && node.canOpen) stack += index
        }
    }

    private fun parseWithin(source: String, inLink: Boolean): RichText {
        val nodes = tokenize(source, inLink)
        processEmphasis(nodes)
        val builder = RichText.Builder()
        for (node in nodes) {
            when (node) {
                is TextNode -> builder.append(node.text, node.bits)
                is CodeNode -> builder.append(node.text, node.bits or CODE)
                is Delim -> builder.append(node.ch.toString().repeat(node.remaining), node.bits)
                is BreakNode -> builder.append(BREAK.toString())
                is LinkNode -> {
                    val children = node.children
                    for (index in 0 until children.length) {
                        val ch = children.text[index]
                        builder.append(ch.toString(), children.bitsAt(index) or node.bits, node.href)
                    }
                }
            }
        }
        return builder.build()
    }

    /* Serializer -------------------------------------------------------------------------------- */

    private class OpenMark(val bit: Int, val href: String?) {
        fun same(other: OpenMark) = bit == other.bit && href == other.href
    }

    private fun escapeText(text: String, full: Boolean): String {
        val out = StringBuilder()
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            val math = MathSpan.at(text, index)
            if (math != null) {
                out.append(text, index, math.to)
                index = math.to
                continue
            }
            val next = text.getOrNull(index + 1)
            when {
                ch == '\\' -> out.append(if (full || next == null || isAsciiPunctuation(next)) "\\\\" else "\\")
                ch == '<' && BR_TAG.containsMatchIn(text.substring(index)) -> out.append("\\<")
                full && ch in "*~`[]" -> out.append('\\').append(ch)
                else -> out.append(ch)
            }
            index++
        }
        return out.toString()
    }

    private fun codeSpan(text: String): String {
        var longest = 0
        var index = 0
        while (index < text.length) {
            if (text[index] == '`') {
                val run = runLength(text, index, '`')
                longest = maxOf(longest, run)
                index += run
            } else {
                index++
            }
        }
        val fence = "`".repeat(longest + 1)
        val pad = text.contains('`') || (text.startsWith(' ') && text.endsWith(' ') && text.trim().isNotEmpty())
        return if (pad) "$fence $text $fence" else "$fence$text$fence"
    }

    private fun destination(href: String): String {
        if (href.isEmpty() || href.any { it.isWhitespace() || it in "()<>" }) {
            val escaped = StringBuilder()
            for (ch in href) {
                if (ch in "\\<>") escaped.append('\\')
                escaped.append(ch)
            }
            return "<$escaped>"
        }
        return href.replace("\\", "\\\\")
    }

    private class Segment(val text: String, val bits: Int, val href: String?, val isBreak: Boolean)

    private fun segments(text: RichText): List<Segment> =
        text.runs().map { run ->
            val value = text.text.substring(run.start, run.end)
            if (value == BREAK.toString()) Segment("", 0, null, true) else Segment(value, run.bits, run.href, false)
        }

    private fun desiredMarks(segment: Segment): List<OpenMark> {
        if (segment.isBreak) return emptyList()
        val marks = DELIMITER_MARKS.filter { segment.bits and it != 0 }.map { OpenMark(it, null) }.toMutableList()
        if (segment.href != null) marks += OpenMark(0, segment.href)
        return marks
    }

    private fun hasMark(segment: Segment?, mark: OpenMark): Boolean {
        if (segment == null || segment.isBreak) return false
        return if (mark.href == null) segment.bits and mark.bit != 0 else segment.href == mark.href
    }

    private fun extent(segments: List<Segment>, index: Int, mark: OpenMark): Int {
        var end = index
        while (hasMark(segments.getOrNull(end), mark)) end++
        return end - index
    }

    private fun openToken(mark: OpenMark): String = if (mark.href == null) token(mark.bit) else "["

    private fun closeToken(mark: OpenMark): String = if (mark.href == null) token(mark.bit) else "](${destination(mark.href)})"

    private fun token(bit: Int): String = when (bit) {
        STRIKE -> "~~"
        BOLD -> "**"
        ITALIC -> "*"
        else -> ""
    }

    private fun serializeWith(text: RichText, full: Boolean): String {
        val segments = segments(text)
        val active = mutableListOf<OpenMark>()
        val out = StringBuilder()
        segments.forEachIndexed { index, segment ->
            val desired = if (segment.isBreak) active.filter { it.href != null } else desiredMarks(segment)
            var keep = 0
            while (keep < active.size && desired.any { it.same(active[keep]) }) keep++
            while (active.size > keep) out.append(closeToken(active.removeAt(active.size - 1)))
            val opening = desired.filter { mark -> active.none { it.same(mark) } }
                .sortedByDescending { extent(segments, index, it) }
            for (mark in opening) {
                active += mark
                out.append(openToken(mark))
            }
            when {
                segment.isBreak -> out.append("<br>")
                segment.bits and CODE != 0 -> out.append(codeSpan(segment.text))
                else -> out.append(escapeText(segment.text, full))
            }
        }
        while (active.isNotEmpty()) out.append(closeToken(active.removeAt(active.size - 1)))
        return out.toString()
    }
}

/** `$...$` and `$$...$$` spans; their delimiters stay in the editable text. Port of `math.ts`. */
internal class MathSpan(val from: Int, val to: Int, val display: Boolean) {
    companion object {
        private fun escapedAt(text: String, index: Int): Boolean {
            var count = 0
            var at = index
            while (at > 0 && text[--at] == '\\') count++
            return count % 2 == 1
        }

        fun at(text: String, from: Int): MathSpan? {
            if (text.getOrNull(from) != '$') return null
            val delimiter = if (text.startsWith("$$", from)) "$$" else "$"
            val start = from + delimiter.length
            var close = text.indexOf(delimiter, start)
            while (close >= 0 && escapedAt(text, close)) close = text.indexOf(delimiter, close + delimiter.length)
            if (close <= start || text.substring(start, close).trim().isEmpty()) return null
            val source = text.substring(start, close)
            if (delimiter == "$" &&
                (source.contains('\n') || InlineMarkdown.isSpace(source.first()) || InlineMarkdown.isSpace(source.last()))
            ) return null
            return MathSpan(from, close + delimiter.length, delimiter == "$$")
        }
    }
}
