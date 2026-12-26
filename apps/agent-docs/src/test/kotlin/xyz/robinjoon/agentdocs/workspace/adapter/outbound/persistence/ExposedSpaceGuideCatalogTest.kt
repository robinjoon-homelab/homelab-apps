package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.application.model.GuideCandidate
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import java.util.UUID

class ExposedSpaceGuideCatalogTest {
    private val database = MigratedH2Database()
    private val catalog = ExposedSpaceGuideCatalog()

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `a guide document is read with its space, title, path, and whether it is in the trash`() {
        val docs = database.inTransaction { insertSpace(space("docs")) }
        val old = document(docs.id, "old-guide")
        // 에이전트 지침이 일반 문서인 스페이스가 있고, 에이전트는 그 문서를 계속 읽는다.
        val guide = database.inTransaction { insertOrdinaryDocument(docs.id, "guide", "규칙") }
        val trashed = requireNotNull(old.trash(at.plusSeconds(5)))
        database.inTransaction { insertDocument(trashed) }
        val missing = DocumentId(UUID.randomUUID())

        val found = database.inTransaction { catalog.find(setOf(guide, old.id, missing)) }

        assertThat(found).containsExactlyInAnyOrder(
            GuideCandidate(guide, docs.id, "Title of guide", "guide", false),
            GuideCandidate(old.id, docs.id, "Title of old-guide", "old-guide", true),
        )
        assertThat(database.inTransaction { catalog.find(emptySet()) }).isEmpty()
    }
}
