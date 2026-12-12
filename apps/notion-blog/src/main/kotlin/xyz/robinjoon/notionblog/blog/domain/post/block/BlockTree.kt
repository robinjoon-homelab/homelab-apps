package xyz.robinjoon.notionblog.blog.domain.post.block

import xyz.robinjoon.notionblog.blog.domain.post.block.content.BlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.LayoutBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.style.BlockStyle

@JvmInline
value class BlockId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "block id must not be blank" }
    }
}

// 생성된 copy는 목록을 그대로 보관한다. 공개 생성자와 copy는 모두 검증 전에 변경 불가능한 사본을 만든다.
@ConsistentCopyVisibility
data class BlockNode private constructor(
    val id: BlockId,
    val content: BlockContent,
    val style: BlockStyle,
    val children: List<BlockNode>,
) {
    constructor(
        id: BlockId,
        content: BlockContent,
        style: BlockStyle = BlockStyle.default,
        children: Collection<BlockNode> = emptyList(),
    ) : this(id, content, style, java.util.List.copyOf(children))

    fun copy(
        id: BlockId = this.id,
        content: BlockContent = this.content,
        style: BlockStyle = this.style,
        children: Collection<BlockNode> = this.children,
    ): BlockNode = BlockNode(id, content, style, children)
}

@ConsistentCopyVisibility
data class BlockTree private constructor(
    val roots: List<BlockNode>,
) {
    constructor(roots: Collection<BlockNode>) : this(java.util.List.copyOf(roots))

    fun copy(roots: Collection<BlockNode> = this.roots): BlockTree = BlockTree(roots)

    init {
        val ids = mutableSetOf<BlockId>()
        roots.forEach { node -> validate(node, ids) }
    }

    private fun validate(
        node: BlockNode,
        ids: MutableSet<BlockId>,
    ) {
        require(ids.add(node.id)) { "block ids must be unique within a block tree" }
        when (val content = node.content) {
            LayoutBlockContent.ColumnList -> {
                require(node.children.all { it.content is LayoutBlockContent.Column }) {
                    "column lists may only contain columns"
                }
            }

            LayoutBlockContent.TabContainer -> {
                require(node.children.all { it.content is LayoutBlockContent.TabItem }) {
                    "tab containers may only contain tab items"
                }
            }

            is LayoutBlockContent.Table -> {
                require(node.children.all { it.content is LayoutBlockContent.TableRow }) {
                    "tables may only contain table rows"
                }
                require(node.children.all { (it.content as LayoutBlockContent.TableRow).cells.size == content.width }) {
                    "table rows must contain exactly the table width"
                }
            }

            else -> {
                Unit
            }
        }
        node.children.forEach { child -> validate(child, ids) }
    }
}
