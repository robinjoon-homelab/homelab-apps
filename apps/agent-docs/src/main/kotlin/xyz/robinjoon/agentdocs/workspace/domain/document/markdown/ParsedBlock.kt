package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDefaults

// A block read from markdown, with the attributes the writer left out.
data class ParsedBlock(
    val block: Block,
    val flowDefaults: FlowDefaults = FlowDefaults(),
)
