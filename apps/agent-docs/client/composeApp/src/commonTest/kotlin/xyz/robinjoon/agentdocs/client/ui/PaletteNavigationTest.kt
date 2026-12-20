package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import xyz.robinjoon.agentdocs.client.ui.search.movePaletteSelection
import xyz.robinjoon.agentdocs.client.ui.search.paletteHits

class PaletteNavigationTest {
    @Test
    fun `palette lists title matches once and moves within its rows`() {
        val results = listOf(
            summary("a/one").copy(kind = "title"),
            summary("a/one").copy(kind = "body"),
            summary("a/two").copy(kind = "comment"),
            summary("b/three").copy(kind = "title"),
        )
        assertEquals(listOf("a/one", "b/three"), paletteHits(results).map { it.path })
        assertEquals(20, paletteHits((1..30).map { summary("p$it") }).size)

        assertEquals(2, movePaletteSelection(1, 1, hits = 2, hasQuery = true), "the full search row follows the hits")
        assertEquals(2, movePaletteSelection(2, 1, hits = 2, hasQuery = true))
        assertEquals(1, movePaletteSelection(1, 1, hits = 2, hasQuery = false))
        assertEquals(0, movePaletteSelection(0, -1, hits = 2, hasQuery = true))
        assertEquals(0, movePaletteSelection(0, 1, hits = 0, hasQuery = false))
    }
}
