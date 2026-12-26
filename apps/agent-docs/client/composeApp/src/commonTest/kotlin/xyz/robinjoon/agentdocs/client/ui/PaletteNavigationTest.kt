package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import xyz.robinjoon.agentdocs.client.ui.search.movePaletteSelection

class PaletteNavigationTest {
    @Test
    fun `palette moves within its rows`() {
        assertEquals(2, movePaletteSelection(1, 1, hits = 2, hasQuery = true), "the full search row follows the hits")
        assertEquals(2, movePaletteSelection(2, 1, hits = 2, hasQuery = true))
        assertEquals(1, movePaletteSelection(1, 1, hits = 2, hasQuery = false))
        assertEquals(0, movePaletteSelection(0, -1, hits = 2, hasQuery = true))
        assertEquals(0, movePaletteSelection(0, 1, hits = 0, hasQuery = false))
    }
}
