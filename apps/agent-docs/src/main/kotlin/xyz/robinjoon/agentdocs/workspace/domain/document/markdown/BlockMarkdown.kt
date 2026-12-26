package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import java.security.MessageDigest

// Writes each block in its single canonical markdown form. The same blocks always give the same bytes, which is what
// makes the block hash a reliable change detector and keeps revisions comparable as text.
object BlockMarkdown {
    private const val HASH_LENGTH = 8
    private const val BYTE_MASK = 0xff
    private const val HEX_RADIX = 16

    // Blocks are separated by one blank line. Annotated output puts "<!-- b:id h:hash -->" before every block.
    fun write(
        blocks: List<Block>,
        annotated: Boolean,
    ): String = parts(blocks, annotated).joinToString("")

    internal fun parts(
        blocks: List<Block>,
        annotated: Boolean,
    ): Sequence<String> =
        blocks.asSequence().mapIndexed { index, block ->
            (if (index == 0) "" else "\n\n") + (if (annotated) annotation(block) + "\n" else "") + of(block)
        }

    fun annotation(block: Block): String = "<!-- b:${block.id} h:${hash(block)} -->"

    // The first 8 hex digits of the SHA-256 of the canonical markdown.
    fun hash(block: Block): String = hash(of(block))

    // Same hash when the caller already rendered the block, so a listing renders each block once.
    fun hash(markdown: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(markdown.toByteArray())
        return digest.joinToString("") { (it.toInt() and BYTE_MASK).toString(HEX_RADIX).padStart(2, '0') }.take(HASH_LENGTH)
    }

    fun of(block: Block): String = if (block is FlowDesignBlock) "```flow-design\n${block.json}\n```" else FlowMarkdown.write(block)
}
