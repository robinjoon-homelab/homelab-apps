package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

// Reads the markdown of a screen flow, as the platform writes it or as an agent writes it without annotations. An
// annotation keeps the id of the block that follows it; a block without one gets a new id. A repeated id is treated as
// a copy and also gets a new id, so the result always has unique ids.
class MarkdownReader private constructor(
    private val lines: List<String>,
) {
    private var index = 0
    private var annotation: Annotation? = null
    private val blocks = ArrayList<ParsedBlock>()
    private val usedIds = HashSet<BlockId>()

    private fun read(): List<ParsedBlock> {
        while (index < lines.size) {
            readNext()
        }
        return blocks
    }

    private fun readNext() {
        val line = lines[index]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            index++
            return
        }
        val parsed = Annotation.parse(trimmed)
        if (parsed != null) {
            annotation = parsed
            index++
            return
        }
        val note = annotation
        annotation = null
        val start = index
        val block = readBlock(line, claimId(note?.id))
        blocks += ParsedBlock(block, FlowMarkdown.defaults(lines.subList(start, index), block))
    }

    private fun readBlock(
        line: String,
        id: BlockId,
    ): Block {
        if (FlowMarkdown.recognizes(line)) return readFlow(id)
        val fence = designFence.matchEntire(line.trim())?.groupValues?.get(1)
        return fence?.let { readDesign(id, it) } ?: throw InvalidDocumentException(
            "a screen flow holds only flow blocks: start each block with a flow heading or a ```flow-design fence, " +
                "not \"${line.take(PREVIEW_LENGTH)}\"",
        )
    }

    private fun readFlow(id: BlockId): Block {
        val content = arrayListOf(lines[index++])
        while (index < lines.size && lines[index].startsWith("- ")) {
            content += lines[index++]
        }
        if (lines.getOrNull(index)?.isBlank() == true && lines.getOrNull(index + 1)?.isNotBlank() == true) {
            val next = lines[index + 1]
            if (Annotation.parse(next) == null && !FlowMarkdown.recognizes(next)) {
                content += ""
                content += next
                index += 2
            }
        }
        return FlowMarkdown.read(id, content)
    }

    private fun readDesign(
        id: BlockId,
        fence: String,
    ): FlowDesignBlock {
        val start = index + 1
        val close = (start until lines.size).firstOrNull { closes(lines[it].trim(), fence) }
        index = 1 + (close ?: throw InvalidDocumentException("flow-design needs a closing fence"))
        return FlowDesignBlock.parse(id, lines.subList(start, close).joinToString("\n"))
    }

    private fun closes(
        line: String,
        fence: String,
    ): Boolean = line.length >= fence.length && line.all { it == fence.first() }

    private fun claimId(declared: BlockId?): BlockId {
        var id = declared?.takeIf { it !in usedIds } ?: BlockId.next()
        while (id in usedIds) {
            id = BlockId.next()
        }
        usedIds += id
        return id
    }

    companion object {
        private const val PREVIEW_LENGTH = 120
        private val designFence = Regex("(`{3,}|~{3,})\\s*flow-design\\s*")

        fun readBlocks(markdown: String): List<ParsedBlock> = MarkdownReader(markdown.replace("\r\n", "\n").split('\n')).read()
    }
}
