package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.style.WidthToken

sealed interface LayoutBlockContent : BlockContent {
    data object Divider : LayoutBlockContent

    data object ColumnList : LayoutBlockContent

    data class Column(
        val width: WidthToken?,
    ) : LayoutBlockContent

    data object TabContainer : LayoutBlockContent

    @ConsistentCopyVisibility
    data class TabItem private constructor(
        val title: List<InlineContent>,
        val icon: BlockIcon?,
    ) : LayoutBlockContent {
        constructor(title: Collection<InlineContent>, icon: BlockIcon?) : this(java.util.List.copyOf(title), icon)

        fun copy(
            title: Collection<InlineContent> = this.title,
            icon: BlockIcon? = this.icon,
        ): TabItem = TabItem(title, icon)
    }

    data class Table(
        val width: Int,
        val hasColumnHeader: Boolean = false,
        val hasRowHeader: Boolean = false,
    ) : LayoutBlockContent {
        init {
            require(width > 0) { "table width must be positive" }
        }
    }

    @ConsistentCopyVisibility
    data class TableRow private constructor(
        val cells: List<List<InlineContent>>,
    ) : LayoutBlockContent {
        constructor(cells: Collection<List<InlineContent>>) : this(cells.snapshotCells())

        fun copy(cells: Collection<List<InlineContent>> = this.cells): TableRow = TableRow(cells)
    }
}
