package xyz.robinjoon.agentdocs.client.editor

/** Inline mark bits, the same set the web editor stores as GFM inline markdown. */
object Marks {
    const val BOLD = 1
    const val ITALIC = 2
    const val STRIKE = 4
    const val CODE = 8
}

/**
 * Inline text as the user sees it: one mark set and link per character, `\n` for a line break.
 * Editing works on this form so the text field never contains markup and IME composition is untouched;
 * markdown is produced only when a block is emitted.
 */
class RichText private constructor(
    val text: String,
    private val bits: IntArray,
    private val hrefs: Array<String?>,
) {
    val length: Int get() = text.length

    fun bitsAt(index: Int): Int = bits[index]

    fun hrefAt(index: Int): String? = hrefs[index]

    fun slice(start: Int, end: Int): RichText {
        val from = start.coerceIn(0, length)
        val to = end.coerceIn(from, length)
        return RichText(text.substring(from, to), bits.copyOfRange(from, to), hrefs.copyOfRange(from, to))
    }

    operator fun plus(other: RichText): RichText {
        if (other.length == 0) return this
        if (length == 0) return other
        return RichText(text + other.text, bits + other.bits, arrayOf(*hrefs, *other.hrefs))
    }

    fun replace(start: Int, end: Int, inserted: RichText): RichText = slice(0, start) + inserted + slice(end, length)

    /** True when every character in the range carries [mark]; an empty range never does. */
    fun hasMark(start: Int, end: Int, mark: Int): Boolean =
        start < end && (start until end).all { text[it] == BREAK || bits[it] and mark != 0 }
            && (start until end).any { text[it] != BREAK }

    fun withMark(start: Int, end: Int, mark: Int, on: Boolean): RichText {
        val next = bits.copyOf()
        for (index in start.coerceAtLeast(0) until end.coerceAtMost(length)) {
            if (text[index] == BREAK) continue
            next[index] = if (on) next[index] or mark else next[index] and mark.inv()
        }
        return RichText(text, next, hrefs)
    }

    fun withLink(start: Int, end: Int, href: String?): RichText {
        val next = hrefs.copyOf()
        for (index in start.coerceAtLeast(0) until end.coerceAtMost(length)) {
            if (text[index] != BREAK) next[index] = href
        }
        return RichText(text, bits, next)
    }

    /** Runs of characters sharing marks and link, used for display. */
    fun runs(): List<Run> {
        val runs = mutableListOf<Run>()
        var start = 0
        while (start < length) {
            var end = start + 1
            while (end < length && bits[end] == bits[start] && hrefs[end] == hrefs[start] &&
                text[end] != BREAK && text[start] != BREAK
            ) end++
            runs += Run(start, end, bits[start], hrefs[start])
            start = end
        }
        return runs
    }

    data class Run(val start: Int, val end: Int, val bits: Int, val href: String?)

    override fun equals(other: Any?): Boolean =
        other is RichText && text == other.text && bits.contentEquals(other.bits) && hrefs.contentEquals(other.hrefs)

    override fun hashCode(): Int = text.hashCode() * 31 + bits.contentHashCode()

    override fun toString(): String = "RichText(${InlineMarkdown.serialize(this)})"

    class Builder {
        private val text = StringBuilder()
        private val bits = ArrayList<Int>()
        private val hrefs = ArrayList<String?>()

        fun append(value: String, mark: Int = 0, href: String? = null): Builder {
            for (ch in value) {
                text.append(ch)
                bits += if (ch == BREAK) 0 else mark
                hrefs += if (ch == BREAK) null else href
            }
            return this
        }

        fun build(): RichText = RichText(text.toString(), bits.toIntArray(), hrefs.toTypedArray())
    }

    companion object {
        const val BREAK = '\n'
        val EMPTY = RichText("", IntArray(0), emptyArray())

        fun plain(text: String, mark: Int = 0, href: String? = null): RichText = Builder().append(text, mark, href).build()
    }
}
