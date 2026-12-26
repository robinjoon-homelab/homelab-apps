package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.application.model.SpaceStatistics

class ExposedSpaceStatisticsCatalogTest {
    private val database = MigratedH2Database()
    private val catalog = ExposedSpaceStatisticsCatalog()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `screen flows outside the trash are counted per space with the latest change`() {
        val docs = database.inTransaction { insertSpace(space("docs")) }
        val empty = database.inTransaction { insertSpace(space("empty")) }
        val kept = document(docs.id, "kept")
        val gone = document(docs.id, "gone")
        database.inTransaction { insertDocument(kept) }
        val trashed = requireNotNull(gone.trash(at.plusSeconds(5)))
        database.inTransaction { insertDocument(trashed) }
        database.inTransaction {
            val ordinary = insertOrdinaryDocument(docs.id, "ordinary", "본문")
            DocumentsTable.update({ DocumentsTable.id eq ordinary.value }) { it[updatedAt] = at.plusSeconds(60).utc() }
        }

        assertThat(
            database.inTransaction { catalog.forSpaces(setOf(docs.id, empty.id)) },
        ).isEqualTo(mapOf(docs.id to SpaceStatistics(1, at)))
    }
}
