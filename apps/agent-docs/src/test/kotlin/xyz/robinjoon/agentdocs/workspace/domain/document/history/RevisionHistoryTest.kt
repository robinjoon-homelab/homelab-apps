package xyz.robinjoon.agentdocs.workspace.domain.document.history

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.workspace.application.WorkspaceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentProperties
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentStatus
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown
import java.util.UUID

class RevisionHistoryTest {
    private val header = DocumentHeader(SpaceId(UUID.randomUUID()), DocumentPath("a"), "Title", DocumentProperties.initial)

    @Test
    fun `moved blocks and removed blocks appear in target order and next to their old predecessor`() {
        val a = screen("aaaa", "A")
        val b = screen("bbbb", "B")
        val c = screen("cccc", "C")

        val changes = BlockDiff.between(listOf(a, b, c), listOf(c, a))

        assertThat(changes.map { it.blockId.value to it.kind }).containsExactly(
            "cccc" to BlockChangeKind.MOVED,
            "aaaa" to BlockChangeKind.MOVED,
            "bbbb" to BlockChangeKind.REMOVED,
        )
    }

    @Test
    fun `consecutive removed blocks keep their old order after the last block that survived before them`() {
        val blocks = listOf("lead", "gon1", "gon2", "mid0", "gon3", "gon4").map { screen(it, it) }
        val (lead, _, _, mid) = blocks.take(4)

        val changes = BlockDiff.between(blocks, listOf(mid, lead))

        assertThat(changes.map { it.blockId.value to it.kind }).containsExactly(
            "mid0" to BlockChangeKind.MOVED,
            "gon3" to BlockChangeKind.REMOVED,
            "gon4" to BlockChangeKind.REMOVED,
            "lead" to BlockChangeKind.MOVED,
            "gon1" to BlockChangeKind.REMOVED,
            "gon2" to BlockChangeKind.REMOVED,
        )
        assertThat(BlockDiff.between(blocks.drop(1), emptyList()).map { it.blockId.value })
            .containsExactly("gon1", "gon2", "mid0", "gon3", "gon4")
    }

    @Test
    fun `a new order of the blocks both sides keep is a change of the document`() {
        val a = screen("aaaa", "A")
        val b = screen("bbbb", "B")
        val c = screen("cccc", "C")

        assertThat(BlockDiff.reordered(listOf(a, b, c), listOf(c, a))).isTrue()
        assertThat(BlockDiff.reordered(listOf(a, b, c), listOf(a, c))).isFalse()
        val diff = RevisionDiff.between(1, listOf(a, b, c), 2, listOf(c, a, b))
        assertThat(diff.changedBlocks).containsExactly(c.id, a.id, b.id)
        assertThat(diff.unified).contains("b:cccc", "b:aaaa", "b:bbbb")
        assertThat(ChangeSummary.of(header, header, diff.changes)).isEqualTo("블록 순서 변경")
    }

    @Test
    fun `the summary names header changes and counts block changes`() {
        val renamed = header.copy(title = "New title", properties = DocumentProperties.of(listOf("x"), DocumentStatus.IN_REVIEW, null))
        val changes =
            BlockDiff.between(
                listOf(screen("aaaa", "A"), screen("bbbb", "B")),
                listOf(screen("aaaa", "A2"), screen("cccc", "C")),
            )

        assertThat(ChangeSummary.of(header, renamed, changes)).isEqualTo("제목 변경, 상태 변경, 태그 변경, 블록 1개 추가, 1개 수정, 1개 삭제")
        assertThat(ChangeSummary.of(header, header, emptyList())).isEqualTo("변경 없음")
    }

    @Test
    fun `line numbers in the unified diff count every line of the blocks before the change`() {
        val before = listOf(screen("aaaa", "one"), screen("bbbb", "two"), screen("cccc", "end"))
        val after = listOf(screen("aaaa", "one"), screen("bbbb", "two!"), screen("cccc", "end"))

        assertThat(RevisionDiff.between(1, before, 2, after).unified)
            .isEqualTo("--- rev 1\n+++ rev 2\n@@ -5,3 +5,3 @@ b:bbbb\n" + lines('-', before[1]) + lines('+', after[1]))
    }

    @Test
    fun `append and remove a block with its blank separator`() {
        val first = screen("aaaa", "alpha")
        val next = screen("bbbb", "beta")
        assertThat(RevisionDiff.between(1, listOf(first), 2, listOf(first, next)).unified)
            .endsWith("@@ -3,0 +4,4 @@ b:bbbb\n+\n" + lines('+', next))
        assertThat(RevisionDiff.between(2, listOf(first, next), 3, listOf(first)).unified)
            .endsWith("@@ -4,4 +3,0 @@ b:bbbb\n-\n" + lines('-', next))
    }

    @Test
    fun `first addition and last removal use empty ranges at line zero`() {
        val only = listOf(screen("aaaa", "alpha"))
        assertThat(RevisionDiff.between(1, emptyList(), 2, only).unified)
            .endsWith("@@ -0,0 +1,3 @@ b:aaaa\n" + lines('+', only.single()))
        assertThat(RevisionDiff.between(2, only, 3, emptyList()).unified)
            .endsWith("@@ -1,3 +0,0 @@ b:aaaa\n" + lines('-', only.single()))
    }

    @Test
    fun `removing a block between two others removes one separating blank line`() {
        val first = screen("aaaa", "one")
        val between = screen("bbbb", "between")
        val last = screen("cccc", "two")
        assertThat(RevisionDiff.between(1, listOf(first, between, last), 2, listOf(first, last)).unified)
            .endsWith("@@ -5,4 +4,0 @@ b:bbbb\n" + lines('-', between) + "-\n")
    }

    @Test
    fun `blocks moving across an unchanged block use nonoverlapping hunks in file order`() {
        val a = screen("aaaa", "first")
        val b = screen("bbbb", "middle")
        val c = screen("cccc", "last")
        assertThat(RevisionDiff.between(1, listOf(a, b, c), 2, listOf(c, b, a)).unified)
            .isEqualTo(
                "--- rev 1\n+++ rev 2\n" +
                    "@@ -1,3 +1,3 @@ b:aaaa b:cccc\n" + lines('-', a) + lines('+', c) +
                    "@@ -9,3 +9,3 @@ b:cccc b:aaaa\n" + lines('-', c) + lines('+', a),
            )
    }

    private fun lines(
        prefix: Char,
        block: Block,
    ): String = BlockMarkdown.of(block).lines().joinToString("") { "$prefix$it\n" }
}
