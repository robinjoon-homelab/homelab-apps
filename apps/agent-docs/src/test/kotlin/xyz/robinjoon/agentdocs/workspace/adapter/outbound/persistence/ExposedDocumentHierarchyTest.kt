package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.revisionOf
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.domain.document.Document
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import java.time.Instant

// The queries that find parents and descendants by path.
class ExposedDocumentHierarchyTest {
    private val database = MigratedH2Database()
    private val documents = ExposedDocumentRepository()
    private val space = database.inTransaction { insertSpace(space("agent-docs")) }
    private val other = database.inTransaction { insertSpace(space("other")) }

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `documents under a path are the live ones whose path continues it, shallow first`() {
        add("payments")
        val deep = add("payments/retry/backoff")
        val child = add("payments/retry")
        add("payments-old/notes")
        add("payments_x")
        trash(add("payments/gone"), at.plusSeconds(1))

        val under = database.inTransaction { documents.lockLiveUnder(space.id, DocumentPath("payments")) }

        assertThat(under.map { it.id }).containsExactly(child.id, deep.id)
    }

    @Test
    fun `documents trashed together are the ones under the path trashed at the same instant`() {
        val trashedAt = at.plusSeconds(10)
        trash(add("payments"), trashedAt)
        val together = trash(add("payments/retry"), trashedAt)
        trash(add("payments/alone"), at.plusSeconds(5))
        add("payments/live")

        val found = database.inTransaction { documents.lockTrashedTogether(space.id, DocumentPath("payments"), trashedAt) }

        assertThat(found.map { it.id }).containsExactly(together.id)
    }

    @Test
    fun `all trashed descendants are selected regardless of when they were trashed`() {
        val first = trash(add("payments/retry"), at.plusSeconds(1))
        val second = trash(add("payments/retry/backoff"), at.plusSeconds(10))
        trash(add("payments-old/notes"), at.plusSeconds(1))
        trash(add("payments_x/notes"), at.plusSeconds(1))
        add("payments/live")
        val elsewhere = document(other.id, "payments/other")
        database.inTransaction { documents.add(elsewhere, revisionOf(elsewhere)) }
        trash(elsewhere, at.plusSeconds(1))

        val found = database.inTransaction { documents.lockTrashedUnder(space.id, DocumentPath("payments")) }

        assertThat(found.map { it.id }).containsExactlyInAnyOrder(first.id, second.id)
    }

    @Test
    fun `expiry selects the old parent but preserves a recently trashed child under a reused path`() {
        val oldParent = trash(add("p"), at)
        add("p")
        val recent = trash(add("p/x"), at.plusSeconds(29 * 86_400L))

        val expired = database.inTransaction { documents.trashedBefore(at.plusSeconds(1)) }

        assertThat(expired).containsExactly(oldParent.id)
        assertThat(database.inTransaction { documents.findById(recent.id) }).isEqualTo(recent)
    }

    @Test
    fun `expiry of screen flows leaves an ordinary document trashed at the same time`() {
        database.inTransaction { insertOrdinaryDocument(space.id, "memo", "본문", at) }
        val flow = trash(add("screens"), at)

        val expired = database.inTransaction { documents.trashedBefore(at.plusSeconds(1)) }

        assertThat(expired).containsExactly(flow.id)
    }

    @Test
    fun `the last trashed document at a path is the one trashed most recently`() {
        trash(add("notes"), at.plusSeconds(1))
        val latest = trash(add("notes"), at.plusSeconds(2))
        add("notes")

        val found = database.inTransaction { documents.lockLastTrashedAt(space.id, DocumentPath("notes")) }

        assertThat(found?.id).isEqualTo(latest.id)
        assertThat(database.inTransaction { documents.lockLastTrashedAt(space.id, DocumentPath("other")) }).isNull()
    }

    private fun add(path: String): Document {
        val created = document(space.id, path)
        return database.inTransaction { documents.add(created, revisionOf(created)) }
    }

    private fun trash(
        document: Document,
        at: Instant,
    ): Document {
        val trashed = requireNotNull(document.trash(at))
        return database.inTransaction { documents.update(trashed, revisionOf(trashed), amended = false) }
    }
}
