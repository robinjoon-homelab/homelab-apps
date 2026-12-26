package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowSettings
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug

object DocumentMarkdown {
    internal fun parts(
        document: Document,
        space: SpaceSlug,
        annotated: Boolean,
        blocks: List<Block>,
    ): Sequence<String> {
        val settings = document.blocks.firstOrNull()
        val frame = (settings as? FlowSettings)?.frame ?: (settings as? FlowDesignBlock)?.string("frame")
        val prefix = (settings as? FlowSettings)?.idPrefix ?: (settings as? FlowDesignBlock)?.string("idPrefix")
        val head = FrontMatter(document.id, document.header, document.version).render(space, frame, prefix)
        return sequenceOf(head) + BlockMarkdown.parts(blocks, annotated) + sequenceOf("\n")
    }
}
