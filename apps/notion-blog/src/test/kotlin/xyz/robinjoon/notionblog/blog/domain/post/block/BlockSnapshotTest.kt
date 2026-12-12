package xyz.robinjoon.notionblog.blog.domain.post.block

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.notionblog.blog.domain.post.block.content.DataColumn
import xyz.robinjoon.notionblog.blog.domain.post.block.content.DataRow
import xyz.robinjoon.notionblog.blog.domain.post.block.content.DataSet
import xyz.robinjoon.notionblog.blog.domain.post.block.content.DataViewContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.HeadingLevel
import xyz.robinjoon.notionblog.blog.domain.post.block.content.LayoutBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.ListBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.MediaBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.MediaType
import xyz.robinjoon.notionblog.blog.domain.post.block.content.MeetingNotesStatus
import xyz.robinjoon.notionblog.blog.domain.post.block.content.ReferenceBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.ReusableBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.SpecialBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.content.TextBlockContent
import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.inline.LinkTarget
import xyz.robinjoon.notionblog.support.fixture.PostFixtures
import java.net.URI
import java.util.Collections

class BlockSnapshotTest {
    private val text = InlineContent.Text("reviewed")
    private val child = BlockNode(BlockId("child"), TextBlockContent.Paragraph(listOf(text)))
    private val parent = BlockNode(BlockId("parent"), TextBlockContent.Toggle(emptyList()))

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `revisions keep validated roots and children when callers later add duplicate ids`(copy: Boolean) {
        val children = mutableListOf(child)
        val node = if (copy) parent.copy(children = children) else BlockNode(parent.id, parent.content, children = children)
        val roots = mutableListOf(node)
        val tree = if (copy) BlockTree(emptyList()).copy(roots = roots) else BlockTree(roots)
        val revision = PostFixtures.revision(PostFixtures.postId(1), PostFixtures.revisionId(1), tree)
        val next = revision.copy(id = PostFixtures.revisionId(2))

        children.add(child)
        roots.add(node)

        assertThat(node.children).containsExactly(child)
        assertThat(tree.roots).containsExactly(node)
        val reviewed = BlockTree(listOf(parent.copy(children = listOf(child))))
        assertThat(revision.content).isEqualTo(reviewed)
        assertThat(next.content).isEqualTo(reviewed)
        assertThatIllegalArgumentException().isThrownBy { BlockTree(roots) }
        assertThatIllegalArgumentException().isThrownBy { tree.copy(roots = listOf(node.copy(children = children))) }
    }

    @Test
    fun `reading the revision cannot expose writable roots children or cell lists`() {
        val cell = mutableListOf(text, InlineContent.Text("second"))
        val row = LayoutBlockContent.TableRow(mutableListOf(cell, emptyList()))
        val children = mutableListOf(child.copy(content = row), BlockNode(BlockId("row"), row))
        val table = BlockNode(BlockId("table"), LayoutBlockContent.Table(2), children = children)
        val revision = PostFixtures.revision(PostFixtures.postId(1), PostFixtures.revisionId(1), BlockTree(mutableListOf(table, parent)))

        val roots = revision.content.roots
        val rows = roots.first().children
        val cells = (rows.first().content as LayoutBlockContent.TableRow).cells
        listOf(roots, rows, cells, cells.first()).forEach { values ->
            assertThatThrownBy { Collections.reverse(values) }.isInstanceOf(UnsupportedOperationException::class.java)
        }
        assertThat(cells.first()).containsExactly(text, InlineContent.Text("second"))
    }

    @Test
    fun `a table keeps the reviewed width and contents after cell lists change`() {
        val cell = mutableListOf(text)
        val cells = mutableListOf(cell)
        val row = LayoutBlockContent.TableRow(cells)
        val copied = row.copy(cells = cells)
        val table = BlockNode(BlockId("table"), LayoutBlockContent.Table(1), children = listOf(child.copy(content = copied)))
        val tree = BlockTree(listOf(table))

        cell.clear()
        cells.clear()

        val expected = LayoutBlockContent.TableRow(listOf(listOf(text)))
        assertThat(row).isEqualTo(expected)
        val stored = tree.roots.single()
        assertThat(stored.children.single().content).isEqualTo(expected)
        assertThatIllegalArgumentException().isThrownBy {
            val emptyRow = child.copy(content = row.copy(cells = cells))
            val invalid = stored.copy(children = listOf(emptyRow))
            tree.copy(roots = listOf(invalid))
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `data views keep columns rows and each cell even when copied`(copy: Boolean) {
        val cell = mutableListOf(text)
        val cells = mutableListOf(cell)
        val row = if (copy) DataRow(emptyList()).copy(cells = cells) else DataRow(cells)
        val rows = mutableListOf(row)
        val column = DataColumn("Title")
        val columns = mutableListOf(column)
        val empty = DataSet("Tasks", listOf(column), emptyList())
        val data = if (copy) empty.copy(columns = columns, rows = rows) else DataSet("Tasks", columns, rows)
        val view = DataViewContent.Table(data)

        columns.clear()
        rows.clear()
        cells.clear()
        cell.clear()

        assertThat(view.data.columns).containsExactly(column)
        assertThat(
            view.data.rows
                .single()
                .cells,
        ).containsExactly(listOf(text))
        assertThatIllegalArgumentException().isThrownBy { data.copy(rows = listOf(row.copy(cells = cells))) }
    }

    @Test
    fun `rich text links captions and titles keep their original contents`() {
        val input = mutableListOf(text)
        val url = URI("https://example.org")
        val links = mutableListOf(LinkTarget.ExternalUrl(url))
        val breadcrumb = ReferenceBlockContent.Breadcrumb(links)
        val code = TextBlockContent.Code(input, "kotlin", input)
        val copiedCode = code.copy(richText = input, caption = input)
        val paragraphs =
            listOf(
                TextBlockContent.Paragraph(input),
                TextBlockContent.Heading(HeadingLevel.ONE, input),
                TextBlockContent.Toggle(input),
                TextBlockContent.Quote(input),
                TextBlockContent.Callout(input, null),
                code,
                copiedCode,
            )
        val items =
            listOf(ListBlockContent.BulletedItem(input), ListBlockContent.NumberedItem(input), ListBlockContent.ToDoItem(input, false))
        val descriptions =
            listOf(
                code.caption,
                copiedCode.caption,
                MediaBlockContent.Media(MediaType.IMAGE, PostFixtures.hosted("post.png"), null, input).caption,
                MediaBlockContent.Bookmark(url, input).caption,
                MediaBlockContent.Embed(url, input).caption,
                ReusableBlockContent.Template(input).title,
                LayoutBlockContent.TabItem(input, null).title,
                SpecialBlockContent.MeetingNotes("Notes", MeetingNotesStatus.COMPLETED, input, null).summary,
            )

        input.clear()
        links.clear()

        assertThat(paragraphs.map { it.richText } + items.map { it.richText } + descriptions).containsOnly(listOf(text))
        assertThat(breadcrumb.items).containsExactly(LinkTarget.ExternalUrl(url))
    }
}
