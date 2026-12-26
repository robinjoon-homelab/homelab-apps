package xyz.robinjoon.agentdocs.workspace.domain.document.edit

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.MarkdownReader

internal object FlowDesignEditor {
    fun apply(
        blocks: List<Block>,
        operation: EditOperation,
        index: Int,
    ): List<Block> =
        when (operation) {
            is EditOperation.Delete -> blocks - family(blocks, operation.target).toSet()
            is EditOperation.Move -> move(blocks, operation)
            is EditOperation.Insert -> insert(blocks, operation, index)
            is EditOperation.Replace -> replace(blocks, operation)
            is EditOperation.ReplaceText -> replaceText(blocks, operation, index)
            is EditOperation.DesignField -> operation.patch.apply(blocks)
        }

    private fun family(
        blocks: List<Block>,
        target: BlockId,
    ): List<Block> {
        val block =
            blocks.firstOrNull { it.id == target } as? FlowDesignBlock ?: throw InvalidEditException("design block $target not found")
        if (block.kind == "settings") throw InvalidEditException("design settings cannot be deleted or moved")
        val parent =
            when (block.kind) {
                "screen" -> "screen"
                "state" -> "state"
                else -> return listOf(block)
            }
        return listOf(block) + blocks.filterIsInstance<FlowDesignBlock>().filter { it.string(parent) == block.designId }
    }

    private fun move(
        blocks: List<Block>,
        operation: EditOperation.Move,
    ): List<Block> {
        val moving = family(blocks, operation.target)
        val rest = blocks - moving.toSet()
        val at = offset(rest, operation.position)
        return rest.take(at) + moving + rest.drop(at)
    }

    private fun offset(
        blocks: List<Block>,
        position: BlockPosition,
    ): Int =
        when (position) {
            BlockPosition.Start -> {
                1
            }

            BlockPosition.End -> {
                blocks.size
            }

            is BlockPosition.Before -> {
                index(blocks, position.id).also {
                    if (it == 0) throw InvalidEditException("settings must remain first")
                }
            }

            is BlockPosition.After -> {
                index(blocks, position.id) + 1
            }
        }

    private fun index(
        blocks: List<Block>,
        id: BlockId,
    ): Int = blocks.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: throw InvalidEditException("invalid design block destination $id")

    private fun insert(
        blocks: List<Block>,
        operation: EditOperation.Insert,
        index: Int,
    ): List<Block> {
        if (operation.blocks.isEmpty()) throw InvalidEditException("operation $index: an insert needs at least one block")
        if (operation.blocks.any { it !is FlowDesignBlock }) throw InvalidEditException("insert a flow-design block")
        return DocumentEditor.insertAt(blocks, offset(blocks, operation.position), operation.blocks)
    }

    private fun replace(
        blocks: List<Block>,
        operation: EditOperation.Replace,
    ): List<Block> {
        val next =
            operation.blocks.singleOrNull() as? FlowDesignBlock ?: throw InvalidEditException("replace one flow-design block at a time")
        val old = blocks.firstOrNull { it.id == operation.target } as? FlowDesignBlock
        if (old?.kind != next.kind ||
            old.designId != next.designId
        ) {
            throw InvalidEditException("a design replacement must keep its model id and kind")
        }
        return DocumentEditor.replace(blocks, operation.target, next)
    }

    private fun replaceText(
        blocks: List<Block>,
        operation: EditOperation.ReplaceText,
        index: Int,
    ): List<Block> {
        val block =
            blocks.firstOrNull { it.id == operation.target }
                ?: throw InvalidEditException("operation $index: block ${operation.target} not found")
        val markdown = BlockMarkdown.of(block)
        if (operation.find.isEmpty()) throw InvalidEditException("operation $index: find text must not be empty")
        val occurrences = markdown.windowed(operation.find.length).count { it == operation.find }
        // Text that is gone was most likely changed by someone after the read, so the answer is the block as it is now.
        if (occurrences == 0) throw EditConflictException(listOf(BlockConflict(block.id, BlockMarkdown.hash(markdown), markdown, block)))
        if (occurrences > 1) {
            throw InvalidEditException("operation $index: find text must occur exactly once in block ${block.id}, found $occurrences")
        }
        val parsed = MarkdownReader.readBlocks(markdown.replace(operation.find, operation.replacement))
        val replaced = parsed.singleOrNull()?.block ?: throw InvalidEditException("operation $index: the replaced text must stay one block")
        return DocumentEditor.replace(blocks, block.id, replaced)
    }
}
