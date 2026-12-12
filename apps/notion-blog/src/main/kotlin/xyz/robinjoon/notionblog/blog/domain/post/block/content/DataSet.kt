package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.inline.LinkTarget
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaSource

@ConsistentCopyVisibility
data class DataSet private constructor(
    val title: String,
    val columns: List<DataColumn>,
    val rows: List<DataRow>,
    val titleColumnIndex: Int?,
) {
    constructor(
        title: String,
        columns: Collection<DataColumn>,
        rows: Collection<DataRow>,
        titleColumnIndex: Int? = null,
    ) : this(title, java.util.List.copyOf(columns), java.util.List.copyOf(rows), titleColumnIndex)

    fun copy(
        title: String = this.title,
        columns: Collection<DataColumn> = this.columns,
        rows: Collection<DataRow> = this.rows,
        titleColumnIndex: Int? = this.titleColumnIndex,
    ): DataSet = DataSet(title, columns, rows, titleColumnIndex)

    init {
        require(title.isNotBlank()) { "data set title must not be blank" }
        require(columns.isNotEmpty()) { "data set columns must not be empty" }
        require(rows.all { it.cells.size == columns.size }) { "data set rows must contain exactly the column count" }
        require(
            titleColumnIndex == null || titleColumnIndex in columns.indices,
        ) { "data set title column index must be within the columns" }
    }
}

data class DataColumn(
    val name: String,
    val widthPixels: Int? = null,
    val wrap: Boolean? = null,
) {
    init {
        require(name.isNotBlank()) { "data column name must not be blank" }
        require(widthPixels == null || widthPixels >= 0) { "data column width must not be negative" }
    }
}

@ConsistentCopyVisibility
data class DataRow private constructor(
    val cells: List<List<InlineContent>>,
    val link: LinkTarget?,
    val icon: BlockIcon?,
    val cover: MediaSource?,
) {
    constructor(
        cells: Collection<List<InlineContent>>,
        link: LinkTarget? = null,
        icon: BlockIcon? = null,
        cover: MediaSource? = null,
    ) : this(cells.snapshotCells(), link, icon, cover)

    fun copy(
        cells: Collection<List<InlineContent>> = this.cells,
        link: LinkTarget? = this.link,
        icon: BlockIcon? = this.icon,
        cover: MediaSource? = this.cover,
    ): DataRow = DataRow(cells, link, icon, cover)
}

// 셀의 개수와 셀 안의 문자열을 같은 시점의 값으로 보존한다.
internal fun Collection<List<InlineContent>>.snapshotCells(): List<List<InlineContent>> =
    java.util.List.copyOf(map { cell -> java.util.List.copyOf(cell) })
