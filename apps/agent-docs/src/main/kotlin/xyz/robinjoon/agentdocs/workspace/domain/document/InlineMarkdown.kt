package xyz.robinjoon.agentdocs.workspace.domain.document

import xyz.robinjoon.agentdocs.workspace.domain.asset.AssetId
import java.util.UUID

// Finds the assets inline markdown links to as [text](asset:ID). Escapes, code spans and math hide a link just as they
// do in the web editor, so text that only shows the syntax never counts as a reference. Whitespace means JavaScript's
// \s, not Java's.
internal object InlineMarkdown {
    fun assetIds(markdown: String): Set<AssetId> =
        buildSet {
            var index = 0
            while (index < markdown.length) {
                val link = if (markdown[index] == '[') linkAt(markdown, index) else null
                link?.let { assetOf(markdown.substring(it.target)) }?.let(::add)
                index = link?.next ?: skippedAt(markdown, index)
            }
        }

    private fun assetOf(target: String): AssetId? =
        assetDestination.matchEntire(target)?.let { AssetId(UUID.fromString(it.groupValues[1])) }

    // The index after what starts here: a whole escape, math or code span, or one character.
    private fun skippedAt(
        source: String,
        index: Int,
    ): Int =
        when (source[index]) {
            '$' -> mathEnd(source, index) ?: (index + 1)
            '\\' -> index + if (isEscape(source, index)) 2 else 1
            '`' -> index + codeSpanLength(source, index)
            else -> index + 1
        }

    private fun mathEnd(
        source: String,
        index: Int,
    ): Int? {
        val delimiter = if (source.startsWith("$$", index)) "$$" else "$"
        val start = index + delimiter.length
        var close = source.indexOf(delimiter, start)
        while (close >= 0 && mathEscapedAt(source, close)) close = source.indexOf(delimiter, close + delimiter.length)
        if (close <= start) return null
        val body = source.substring(start, close)
        if (body.isBlank() || (delimiter == "$" && (body.first().isWhitespace() || body.last().isWhitespace()))) return null
        return close + delimiter.length
    }

    private fun mathEscapedAt(
        source: String,
        index: Int,
    ): Boolean = source.take(index).takeLastWhile { it == '\\' }.length % 2 == 1

    // A code span closes on a backtick run of the same length; an unclosed run is literal.
    private fun codeSpanLength(
        source: String,
        index: Int,
    ): Int {
        val run = runLength(source, index)
        val close = codeClose(source, index + run, run)
        return if (close < 0) run else close + run - index
    }

    private fun codeClose(
        source: String,
        from: Int,
        length: Int,
    ): Int {
        var at = source.indexOf('`', from)
        while (at >= 0 && runLength(source, at) != length) {
            at = source.indexOf('`', at + runLength(source, at))
        }
        return at
    }

    private fun runLength(
        source: String,
        start: Int,
    ): Int {
        var end = start
        while (end < source.length && source[end] == '`') end++
        return end - start
    }

    // Links do not nest, so the scan goes on after the whole link.
    private fun linkAt(
        source: String,
        index: Int,
    ): Link? {
        val open = linkTextEnd(source, index) + 1
        val end = if (open > 0) destinationEnd(source, open) else -1
        if (end < 0) return null
        return Link(if (source[open + 1] == '<') open + 2 until end - 2 else open + 1 until end - 1, end)
    }

    // The ] that closes the [ at open, counting nested brackets and skipping escapes and code spans.
    private fun linkTextEnd(
        source: String,
        open: Int,
    ): Int {
        var depth = 0
        var index = open
        while (index < source.length) {
            val skipped = skippedInLinkText(source, index)
            depth += if (skipped > 0) 0 else depthChange(source[index], '[', ']')
            if (skipped == 0 && source[index] == ']' && depth == 0) return index
            index += maxOf(skipped, 1)
        }
        return -1
    }

    private fun skippedInLinkText(
        source: String,
        index: Int,
    ): Int =
        when {
            isEscape(source, index) -> 2
            source[index] == '`' -> codeSpanLength(source, index)
            else -> 0
        }

    private fun depthChange(
        char: Char,
        open: Char,
        close: Char,
    ): Int =
        when (char) {
            open -> 1
            close -> -1
            else -> 0
        }

    // The index after a (target) that starts at open, or -1 when there is none.
    private fun destinationEnd(
        source: String,
        open: Int,
    ): Int =
        when {
            source.getOrNull(open) != '(' -> -1
            source.getOrNull(open + 1) == '<' -> angleDestinationEnd(source, open + 1)
            else -> bareDestinationEnd(source, open + 1)
        }

    private fun angleDestinationEnd(
        source: String,
        start: Int,
    ): Int {
        val close = source.indexOf('>', start + 1)
        if (close < 0 || source.getOrNull(close + 1) != ')') return -1
        val target = source.substring(start + 1, close).replace("\\<", "").replace("\\>", "")
        return if ('<' in target || '\n' in target) -1 else close + 2
    }

    // A bare target has no whitespace and balanced parentheses.
    private fun bareDestinationEnd(
        source: String,
        start: Int,
    ): Int {
        var depth = 0
        var index = start
        while (index < source.length && source[index] !in javaScriptWhitespace) {
            if (source[index] == ')' && depth == 0) return index + 1
            depth += depthChange(source[index], '(', ')')
            index += if (isEscape(source, index)) 2 else 1
        }
        return -1
    }

    private fun isEscape(
        source: String,
        index: Int,
    ): Boolean = source[index] == '\\' && source.getOrNull(index + 1)?.let { it in asciiPunctuation } == true

    private class Link(
        val target: IntRange,
        val next: Int,
    )

    private val assetDestination = Regex("asset:([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})")
    private const val JAVA_SCRIPT_WHITESPACE =
        "\t\n\u000B\u000C\r              " +
            "    　"
    private val javaScriptWhitespace = JAVA_SCRIPT_WHITESPACE.toSet()
    private val asciiPunctuation = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~".toSet()
}
