package xyz.robinjoon.agentdocs.client.ui.space

import kotlin.test.*
import kotlin.time.Instant
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.home.homeInitial

class SpaceOverviewRulesTest {
    @Test
    fun cardUsesFirstUnicodeCharacter() {
        assertEquals("?", homeInitial(" "))
        assertEquals("A", homeInitial(" agent"))
        assertEquals("📚", homeInitial("📚자료"))
    }

    @Test
    fun commentsFollowTheEightMostRecentDocuments() {
        val docs = (1..9).map { ClientSummary("$it", "s", "path", "name", updatedAt = "2026-01-0$it") }
        val threads = docs.map { ClientThread(it.id, emptyList(), "open", documentId = it.id) }
        val groups = openGroups(recentDocuments(docs), threads + threads.first().copy(documentId = "9", status = "resolved"))
        assertEquals((9 downTo 2).map { "$it" }, groups.map { it.first.id })
        assertEquals(1, groups.first().second.size)
    }

    @Test
    fun activityPrefersThreadThenRevisionThenDocument() {
        val event = ClientActivity("a", "x", "owner", "human", "d", null, "t", 3, "", "")
        val docs = listOf(ClientSummary("d", "s", "path", "name"))
        assertEquals(Route.Document("d", "t"), activityRoute(event, docs))
        assertEquals(Route.History("d", 3), activityRoute(event.copy(threadId = null), docs))
        assertEquals(Route.Feature("flow", "s", "d"), activityRoute(event.copy(threadId = null, revision = null), docs))
        assertEquals(Route.Document("d"), activityRoute(event.copy(threadId = null, revision = null), emptyList()))
        assertNull(activityRoute(event.copy(documentId = null), docs))
    }

    @Test
    fun activityWindowCombinesFiltersAndResetClearsThem() {
        val now = Instant.parse("2026-02-01T10:00:00Z")
        assertNull(ActivityFilters().since(now))
        assertFalse(ActivityFilters().active)
        val filters = ActivityFilters("document.created", "agent", 168)
        assertEquals("2026-01-25T10:00:00Z", filters.since(now))
        assertEquals("2026-01-31T10:00:00Z", filters.copy(hours = 24).since(now))
        assertEquals("2026-01-02T10:00:00Z", filters.copy(hours = 720).since(now))
        assertTrue(filters.copy(hours = 0).active)
    }
}
