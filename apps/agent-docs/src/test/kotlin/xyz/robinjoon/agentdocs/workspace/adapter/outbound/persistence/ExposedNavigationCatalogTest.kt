package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.flow
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.screen
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.application.model.NavigationDocument
import xyz.robinjoon.agentdocs.workspace.application.model.NavigationPage
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import java.time.Instant
import java.util.UUID

class ExposedNavigationCatalogTest {
    private val database = MigratedH2Database()
    private val catalog = ExposedNavigationCatalog()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `personal pages count live documents of the given spaces and return the latest marked first`() {
        val visible = database.inTransaction { insertSpace(space("visible").archive(at)) }
        val hidden = database.inTransaction { insertSpace(space("hidden")) }
        val older = document(visible.id, "older")
        val newer = document(visible.id, "newer")
        val favorite = document(visible.id, "favorite")
        val trashed = requireNotNull(document(visible.id, "trashed").trash(at))
        val secret = document(hidden.id, "secret")
        val user = UUID.randomUUID()
        database.inTransaction {
            listOf(older, newer, favorite, trashed, secret).forEach { insertDocument(it) }
            mark(user, older, at, at.plusSeconds(1))
            mark(user, newer, at.plusSeconds(1))
            mark(user, trashed, at.plusSeconds(2))
            mark(user, secret, at.plusSeconds(3))
            mark(UUID.randomUUID(), favorite, at.plusSeconds(4))
            mark(user, favorite, null, at)
            // 일반 문서를 보고 즐겨찾기한 기록도 남아 있다.
            mark(user, insertOrdinaryDocument(visible.id, "ordinary", "본문"), at.plusSeconds(5), at.plusSeconds(5))
        }

        val recent = database.inTransaction { catalog.recent(user, setOf(visible.id), 1) }
        val favorites = database.inTransaction { catalog.favorites(user, setOf(visible.id, hidden.id), 10) }

        assertThat(recent).isEqualTo(
            NavigationPage(listOf(NavigationDocument(newer.id, visible.id, "visible", "visible", "newer", "Title of newer", "flow")), 2),
        )
        assertThat(favorites.documents.map { it.id }).containsExactly(older.id, favorite.id)
        assertThat(favorites.total).isEqualTo(2)
        assertThat(database.inTransaction { catalog.recent(user, emptySet(), 10) }).isEqualTo(NavigationPage(emptyList(), 0))
    }

    @Test
    fun `documents marked at the same time come in document id order across the page limit`() {
        val space = database.inTransaction { insertSpace(space("visible")) }

        fun withId(
            id: String,
            path: String,
        ) = Document.create(DocumentId(UUID.fromString(id)), document(space.id, path).header, flow(screen("page01", "Page")), at)
        val later = withId("00000000-0000-4000-8000-000000000002", "later")
        val earlier = withId("00000000-0000-4000-8000-000000000001", "earlier")
        val user = UUID.randomUUID()
        database.inTransaction {
            listOf(later, earlier).forEach {
                insertDocument(it)
                mark(user, it, at, at)
            }
        }

        val pages = database.inTransaction { listOf(catalog.recent(user, setOf(space.id), 1), catalog.favorites(user, setOf(space.id), 1)) }

        pages.forEach { page ->
            assertThat(page.documents.map { it.id }).containsExactly(earlier.id)
            assertThat(page.total).isEqualTo(2)
        }
    }

    private fun mark(
        user: UUID,
        document: Document,
        viewed: Instant?,
        favorite: Instant? = null,
    ) = mark(user, document.id, viewed, favorite)

    private fun mark(
        user: UUID,
        document: DocumentId,
        viewed: Instant?,
        favorite: Instant?,
    ) {
        PersonalDocumentsTable.insert {
            it[userId] = user
            it[documentId] = document.value
            it[viewedAt] = viewed?.utc()
            it[favoriteAt] = favorite?.utc()
        }
    }
}
