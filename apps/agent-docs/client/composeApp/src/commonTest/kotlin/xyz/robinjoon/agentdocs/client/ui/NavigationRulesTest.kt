package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import xyz.robinjoon.agentdocs.client.ui.common.relativeTime
import xyz.robinjoon.agentdocs.client.ui.navigation.ancestorPaths
import xyz.robinjoon.agentdocs.client.ui.navigation.buildPathTree
import xyz.robinjoon.agentdocs.client.ui.navigation.pathProblem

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
    fun `every missing level above a document is a folder of its own`() {
        val (folder) = buildPathTree(listOf(summary("plans/2026/login"), summary("plans/2026/search")))
        assertEquals("plans", folder.path)
        assertNull(folder.document)
        val year = folder.children.single()
        assertEquals("plans/2026" to "2026", year.path to year.label)
        assertNull(year.document)
        assertEquals(listOf("plans/2026/login", "plans/2026/search"), year.children.map { it.document?.path })
    }

    @Test
    fun `ancestors come from the path`() {
        assertEquals(listOf("a", "a/b"), ancestorPaths("a/b/c"))
        assertEquals(emptyList(), ancestorPaths("a"))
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
    fun `relative time counts back from now and falls back to the date`() {
        val now = 1_766_000_000_000L
        assertEquals("방금 전", relativeTime("2025-12-17T19:33:10Z", now))
        assertEquals("5분 전", relativeTime("2025-12-17T19:28:20Z", now))
        assertEquals("2025-11-01", relativeTime("2025-11-01T00:00:00Z", now))
        assertEquals("내일", relativeTime("내일", now))
    }
}
