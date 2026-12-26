package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId

// "<!-- b:id h:hash -->" before a block; the tables of stored ordinary documents add "cols:c1,c2". An id that is not a
// valid block id is ignored rather than rejected, so a mistyped annotation costs only the id, never the content.
internal data class Annotation(
    val id: BlockId?,
) {
    companion object {
        private val pattern = Regex("<!--\\s*b:(\\S+?)(?:\\s+h:\\S+?)?(?:\\s+cols:\\S*?)?\\s*-->")
        private val idPattern = Regex("[a-z0-9]{4,16}")

        fun parse(line: String): Annotation? {
            val match = pattern.matchEntire(line) ?: return null
            return Annotation(match.groupValues[1].takeIf(idPattern::matches)?.let(::BlockId))
        }
    }
}
