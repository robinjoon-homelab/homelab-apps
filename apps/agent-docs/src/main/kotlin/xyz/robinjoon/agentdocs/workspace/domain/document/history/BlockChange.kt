package xyz.robinjoon.agentdocs.workspace.domain.document.history

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId

data class BlockChange(
    val blockId: BlockId,
    val kind: BlockChangeKind,
    val before: Block?,
    val after: Block?,
)
