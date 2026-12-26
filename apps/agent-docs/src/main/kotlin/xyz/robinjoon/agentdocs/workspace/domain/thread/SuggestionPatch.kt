package xyz.robinjoon.agentdocs.workspace.domain.thread

import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowElement
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowScreen
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowSettings
import xyz.robinjoon.agentdocs.workspace.domain.document.edit.BlockConflict
import xyz.robinjoon.agentdocs.workspace.domain.document.edit.EditConflictException
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown

object SuggestionPatch {
    fun apply(
        blocks: List<Block>,
        basis: SuggestionBasis,
    ): List<Block> {
        val id = blockId(basis.anchor)
        val block = blocks.firstOrNull { it.id == id }
        if (block == null || BlockMarkdown.hash(block) != basis.hash) conflict(block, id)
        val anchor = basis.anchor
        if (anchor is Anchor.Whole && anchor.viewedStateId != null && AnchorResolver.resolve(anchor, blocks) == AnchorResolution.Detached) {
            conflict(block, id)
        }
        val changed =
            when (anchor) {
                is Anchor.Whole -> withDescription(block, basis)

                // 화면 흐름 블록의 글 일부는 마크다운 한 구간과 짝지을 수 없어, 설명 전체를 바꾸는 제안만 적용한다.
                is Anchor.Text -> conflict(block, id)

                Anchor.Document -> throw InvalidThreadException("document-wide suggestions are not supported")
            }
        return blocks.map { if (it.id == id) changed else it }
    }

    fun blockId(anchor: Anchor): BlockId =
        when (anchor) {
            is Anchor.Whole -> anchor.blockId
            is Anchor.Text -> anchor.blockId
            Anchor.Document -> throw InvalidThreadException("a suggestion needs a range")
        }

    private fun withDescription(
        block: Block,
        basis: SuggestionBasis,
    ): Block =
        when (block) {
            is FlowDesignBlock -> {
                designDescription(block, basis)
            }

            is FlowScreen -> {
                if (block.desc != basis.before) conflict(block, block.id)
                block.copy(desc = basis.after)
            }

            is FlowElement -> {
                if (block.text.desc != basis.before) conflict(block, block.id)
                block.copy(text = block.text.copy(desc = basis.after))
            }

            is FlowSettings -> {
                throw InvalidThreadException("flow settings have no description to suggest on")
            }
        }

    private fun designDescription(
        block: FlowDesignBlock,
        basis: SuggestionBasis,
    ): FlowDesignBlock {
        if (block.kind !in setOf("screen", "state", "annotation")) throw InvalidThreadException("design suggestion needs a description")
        if (block.string("description").orEmpty() != basis.before) conflict(block, block.id)
        return block.withFields(block.fields + ("description" to basis.after))
    }

    private fun conflict(
        block: Block?,
        id: BlockId,
    ): Nothing {
        val latest = BlockConflict(id, block?.let(BlockMarkdown::hash), block?.let(BlockMarkdown::of), block)
        throw EditConflictException(listOf(latest))
    }
}
