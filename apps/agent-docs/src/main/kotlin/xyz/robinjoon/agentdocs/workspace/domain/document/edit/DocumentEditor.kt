package xyz.robinjoon.agentdocs.workspace.domain.document.edit

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown

// Applies a batch of block operations all or nothing. Every guarded block is checked against the state the writer
// read before anything is applied, so one stale block stops the whole batch and every conflict is reported at once.
object DocumentEditor {
    const val MAX_OPERATIONS = 200

    fun apply(
        blocks: List<Block>,
        operations: List<EditOperation>,
    ): List<Block> {
        if (operations.isEmpty() || operations.size > MAX_OPERATIONS) {
            throw InvalidEditException("an edit has 1 to $MAX_OPERATIONS operations")
        }
        requireUnchanged(blocks, operations)
        return operations.foldIndexed(blocks) { index, current, operation ->
            if (current.firstOrNull() is FlowDesignBlock) {
                FlowDesignEditor.apply(current, operation, index)
            } else {
                FlowEditor.apply(current, operation)
            }
        }
    }

    private fun requireUnchanged(
        blocks: List<Block>,
        operations: List<EditOperation>,
    ) {
        val byId = blocks.associateBy { it.id }
        val conflicts =
            operations
                .mapNotNull(::guardOf)
                .mapNotNull { (id, expected) -> conflictOf(byId[id], id, expected) }
                .distinctBy { it.blockId }
        if (conflicts.isNotEmpty()) {
            throw EditConflictException(conflicts)
        }
    }

    private fun guardOf(operation: EditOperation): Pair<BlockId, String>? =
        when (operation) {
            is EditOperation.Replace -> operation.target to operation.expectedHash
            is EditOperation.Delete -> operation.target to operation.expectedHash
            is EditOperation.Move -> operation.target to operation.expectedHash
            is EditOperation.ReplaceText -> operation.target to operation.expectedHash
            is EditOperation.Insert, is EditOperation.DesignField -> null
        }

    private fun conflictOf(
        block: Block?,
        id: BlockId,
        expected: String,
    ): BlockConflict? {
        if (block == null) return BlockConflict(id, null, null)
        val hash = BlockMarkdown.hash(block)
        return if (hash == expected) null else BlockConflict(id, hash, BlockMarkdown.of(block), block)
    }

    internal fun replace(
        blocks: List<Block>,
        target: BlockId,
        next: Block,
    ): List<Block> = blocks.map { if (it.id == target) next.withId(target) else it }

    // New blocks never take an id that is already in the document, even when the writer pasted an annotation.
    internal fun insertAt(
        blocks: List<Block>,
        at: Int,
        added: List<Block>,
    ): List<Block> {
        val taken = blocks.map { it.id }.toMutableSet()
        val fresh =
            added.map { block ->
                val id = if (block.id in taken) generateSequence { BlockId.next() }.first { it !in taken } else block.id
                taken += id
                block.withId(id)
            }
        return blocks.take(at) + fresh + blocks.drop(at)
    }
}
