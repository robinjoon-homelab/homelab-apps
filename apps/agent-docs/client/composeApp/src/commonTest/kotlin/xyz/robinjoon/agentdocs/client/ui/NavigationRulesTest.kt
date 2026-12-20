package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import xyz.robinjoon.agentdocs.client.ui.common.relativeTime
import xyz.robinjoon.agentdocs.client.ui.history.Change
import xyz.robinjoon.agentdocs.client.ui.history.diffBlocks
import xyz.robinjoon.agentdocs.client.ui.history.wordDiff
import xyz.robinjoon.agentdocs.client.ui.navigation.ancestorPaths
import xyz.robinjoon.agentdocs.client.ui.navigation.buildPathTree
import xyz.robinjoon.agentdocs.client.ui.navigation.parentPath
import xyz.robinjoon.agentdocs.client.ui.navigation.pathProblem
import xyz.robinjoon.agentdocs.client.ui.navigation.suggestedPath

class NavigationRulesTest {
    @Test
    fun `tree puts parents with children first, then names, and keeps folders without a document`() {
        val tree = buildPathTree(
            listOf(summary("zeta"), summary("guides", "가이드"), summary("guides/deploy"), summary("old/note"), summary("alpha")),
        )

        assertEquals(listOf("guides", "old", "alpha", "zeta"), tree.map { it.name })
        assertEquals("가이드", tree[0].label)
        assertNull(tree[1].document)
        assertEquals("old", tree[1].label)
        assertEquals(listOf("guides/deploy"), tree[0].children.map { it.path })
    }

    @Test
    fun `ancestors and parent come from the path`() {
        assertEquals(listOf("a", "a/b"), ancestorPaths("a/b/c"))
        assertEquals("a/b", parentPath("a/b/c"))
        assertNull(parentPath("a"))
    }

    @Test
    fun `paths follow the server segment rules`() {
        assertNull(pathProblem("기획/제품-화면_흐름.v2"))
        assertNotNull(pathProblem(""))
        assertNotNull(pathProblem("/a"))
        assertNotNull(pathProblem("a//b"))
        assertNotNull(pathProblem("a b"))
        assertNotNull(pathProblem("x".repeat(81)))
        assertNotNull(pathProblem((1..11).joinToString("/") { "s$it" }))
    }

    @Test
    fun `an empty path field is filled from the title under the parent`() {
        assertEquals("guides/배포-절차", suggestedPath(" 배포 절차 ", "guides"))
        assertEquals("새-문서", suggestedPath("!!!", null))
    }

    @Test
    fun `history diff keeps removed blocks where they were`() {
        val before = listOf(paragraph("a", "A"), paragraph("b", "B"), paragraph("c", "C"))
        val after = listOf(paragraph("a", "A2"), paragraph("c", "C"), paragraph("d", "D"))

        val diff = diffBlocks(before, after)

        assertEquals(listOf("a", "b", "c", "d"), diff.map { it.block.id })
        assertEquals(listOf(Change.CHANGED, Change.REMOVED, Change.SAME, Change.ADDED), diff.map { it.change })
    }

    @Test
    fun `word diff marks inserted and removed words`() {
        val runs = wordDiff("문서를 빠르게 연다", "문서를 천천히 연다")

        assertEquals(listOf("문서를 " to null, "빠르게 " to false, "천천히 " to true, "연다" to null), runs)
    }

    @Test
    fun `relative time counts back from now and falls back to the date`() {
        val now = 1_766_000_000_000L
        assertEquals("방금 전", relativeTime("2025-12-17T19:33:10Z", now))
        assertEquals("5분 전", relativeTime("2025-12-17T19:28:20Z", now))
        assertEquals("2025-11-01", relativeTime("2025-11-01T00:00:00Z", now))
        assertEquals("내일", relativeTime("내일", now))
    }
}
