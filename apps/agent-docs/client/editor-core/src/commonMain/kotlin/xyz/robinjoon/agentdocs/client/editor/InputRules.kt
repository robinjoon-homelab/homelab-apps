package xyz.robinjoon.agentdocs.client.editor

/**
 * Typed markdown that turns into marks, the same rules and order as the web editor's Tiptap marks:
 * `**bold**`, `__bold__`, `*italic*`, `_italic_`, `~~strike~~` and `` `code` ``. The delimiters are
 * removed, the text between them gets the mark, and the next typed character does not.
 */
object InputRules {
    private class MarkRule(val mark: Int, val find: (String) -> Pair<Int, Pair<String, String>>?)

    private fun regexRule(mark: Int, pattern: String): MarkRule {
        val regex = Regex(pattern)
        return MarkRule(mark) { text ->
            regex.find(text)?.let { match -> match.range.first to (match.value to match.groupValues.last()) }
        }
    }

    // Tiptap's code rule is a function so the character before the opening backtick is not deleted.
    private val codeRule = MarkRule(Marks.CODE) { text ->
        val match = Regex("`([^`]+)`(?!`)$").find(text)
        if (match == null || (match.range.first > 0 && text[match.range.first - 1] == '`')) null
        else match.range.first to (match.value to match.groupValues[1])
    }

    private val rules = listOf(
        regexRule(Marks.BOLD, """(?:^|\s)(\*\*(?!\s+\*\*)((?:[^*]+))\*\*(?!\s+\*\*))$"""),
        regexRule(Marks.BOLD, """(?:^|\s)(__(?!\s+__)((?:[^_]+))__(?!\s+__))$"""),
        regexRule(Marks.ITALIC, """(?:^|\s)(\*(?!\s+\*)((?:[^*]+))\*(?!\s+\*))$"""),
        regexRule(Marks.ITALIC, """(?:^|\s)(_(?!\s+_)((?:[^_]+))_(?!\s+_))$"""),
        regexRule(Marks.STRIKE, """(?:^|\s)(~~(?!\s+~~)((?:[^~]+))~~(?!\s+~~))$"""),
        codeRule,
    )

    /** A mark rule applied to [rich] whose caret is at [caret], or null when none matches. */
    class Applied(val rich: RichText, val caret: Int, val mark: Int)

    /**
     * Runs the rules on the text before [caret]. [codeNearby] means a character next to the insertion
     * point was inline code before typing; like Tiptap, no rule runs there.
     */
    fun apply(rich: RichText, caret: Int, codeNearby: Boolean): Applied? {
        if (codeNearby) return null
        val text = rich.text.substring(0, caret)
        for (rule in rules) {
            val (from, found) = rule.find(text) ?: continue
            val (full, capture) = found
            if (capture.isEmpty()) continue
            val startSpaces = full.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val textStart = from + full.indexOf(capture)
            val textEnd = textStart + capture.length
            var next = rich
            if (textEnd < caret) next = next.replace(textEnd, caret, RichText.EMPTY)
            if (textStart > from + startSpaces) next = next.replace(from + startSpaces, textStart, RichText.EMPTY)
            val markStart = from + startSpaces
            val markEnd = markStart + capture.length
            return Applied(next.withMark(markStart, markEnd, rule.mark, true), markEnd, rule.mark)
        }
        return null
    }
}

/**
 * Links typed or pasted addresses. The web uses linkifyjs with every top-level domain; this keeps to
 * `http(s)://` addresses, `www.` hosts, common domains and e-mail addresses.
 */
object Autolink {
    private val TRAILING = ".,;:!?'\"".toSet()
    private val DOMAIN = Regex(
        """^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+(?:com|net|org|io|dev|app|co|kr|xyz|me|ai|so|gg|tv|info|biz|us|uk|jp|de|fr|edu|gov)(?::\d+)?(?:[/?#]\S*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val EMAIL = Regex("""^[a-z0-9._%+-]+@(?:[a-z0-9-]+\.)+[a-z]{2,}$""", RegexOption.IGNORE_CASE)

    /** The link address for [word], or null when it is not an address. Defaults to https like the web. */
    fun href(word: String): String? = when {
        Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(word) && word.substringAfter("://").isNotEmpty() -> word
        word.startsWith("www.", ignoreCase = true) && word.length > 4 && DOMAIN.matches(word) -> "https://$word"
        EMAIL.matches(word) -> "mailto:$word"
        DOMAIN.matches(word) -> "https://$word"
        else -> null
    }

    /** Trims punctuation that ends a sentence, and a closing parenthesis without its opening one. */
    private fun trimmed(word: String): String {
        var end = word.length
        while (end > 0) {
            val last = word[end - 1]
            val unbalanced = last == ')' && word.substring(0, end).count { it == '(' } < word.substring(0, end).count { it == ')' }
            if (last in TRAILING || unbalanced) end-- else break
        }
        return word.substring(0, end)
    }

    /** Links the word that ends at [end] (just before a typed space or Enter), unless it is code or already a link. */
    fun linkWordBefore(rich: RichText, end: Int): RichText {
        var start = end
        while (start > 0 && !rich.text[start - 1].isWhitespace()) start--
        return linkRange(rich, start, end)
    }

    /** Links every address in [rich] that is not code or a link yet; used for pasted text. */
    fun linkAll(rich: RichText): RichText {
        var result = rich
        var index = 0
        while (index < result.length) {
            if (result.text[index].isWhitespace()) {
                index++
                continue
            }
            var end = index
            while (end < result.length && !result.text[end].isWhitespace()) end++
            result = linkRange(result, index, end)
            index = end
        }
        return result
    }

    private fun linkRange(rich: RichText, start: Int, end: Int): RichText {
        if (start >= end) return rich
        val word = trimmed(rich.text.substring(start, end))
        if (word.isEmpty()) return rich
        val wordEnd = start + word.length
        if ((start until wordEnd).any { rich.hrefAt(it) != null || rich.bitsAt(it) and Marks.CODE != 0 }) return rich
        val href = href(word) ?: return rich
        return rich.withLink(start, wordEnd, href)
    }
}
