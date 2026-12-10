package xyz.robinjoon.notionblog.blog.adapter.outbound.persistence.exposed.post

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import xyz.robinjoon.notionblog.blog.adapter.outbound.persistence.exposed.ExposedPostMigrationMappingRepository
import xyz.robinjoon.notionblog.blog.adapter.outbound.persistence.exposed.table.MigrationJobTable
import xyz.robinjoon.notionblog.blog.application.model.MigrationFields
import xyz.robinjoon.notionblog.blog.application.model.MigrationSelection
import xyz.robinjoon.notionblog.blog.domain.post.PostVisibility
import xyz.robinjoon.notionblog.support.fixture.PostFixtures
import xyz.robinjoon.notionblog.support.persistence.MigratedPostgresDatabase
import xyz.robinjoon.notionblog.support.persistence.PostRows
import xyz.robinjoon.notionblog.support.persistence.PostgresAdapterTest

class ExposedPostMigrationMappingRepositoryTest : PostgresAdapterTest() {
    private val repository = ExposedPostMigrationMappingRepository()
    private val postId = PostFixtures.postId(1)
    private val document = PostFixtures.document("migrated")
    private val selection = MigrationSelection("data-source", MigrationFields("title", "summary", "tags", "date"))

    @Test
    fun `mapping round trips by its source document and remains absent for other sources`() {
        database.inTransaction {
            PostRows.post(postId, document)
            PostRows.publication(postId, PostVisibility.PRIVATE, null, null)
            repository.save(postId, selection)

            assertThat(repository.find(document)).isEqualTo(selection)
            assertThat(repository.find(PostFixtures.document("other"))).isNull()
        }
    }

    @Test
    fun `upgrading a V12 database preserves its mapping and adds the jobs table`() {
        val historical = selection.copy(dataSourceId = "previous-source")
        MigratedPostgresDatabase(target = "12").use { previous ->
            previous.inTransaction {
                PostRows.post(postId, document)
                PostRows.publication(postId, PostVisibility.PRIVATE, null, null)
                repository.save(postId, historical)
            }
            previous.migrate()
            previous.migrate()

            previous.inTransaction {
                assertThat(repository.find(document)).isEqualTo(historical)
                assertThat(MigrationJobTable.selectAll().count()).isZero()
            }
            database.inTransaction { assertThat(repository.find(document)).isNull() }
        }
    }

    @Test
    fun `another migration cannot overwrite a mapping`() {
        database.inTransaction {
            PostRows.post(postId, document)
            PostRows.publication(postId, PostVisibility.PRIVATE, null, null)
            repository.save(postId, selection)
        }
        val duplicate =
            assertThrows<ExposedSQLException> {
                database.inTransaction { repository.save(postId, MigrationSelection("different", MigrationFields("new-title"))) }
            }
        assertThat(duplicate.sqlState).isEqualTo("23505")
        database.inTransaction {
            assertThat(repository.find(document)).isEqualTo(selection)
        }
    }

    @Test
    fun `a mapping requires a managed post`() {
        database.inTransaction {
            PostRows.post(postId, document)
        }
        val unmanaged = assertThrows<ExposedSQLException> { database.inTransaction { repository.save(postId, selection) } }
        assertThat(unmanaged.sqlState).isEqualTo("23503")
    }
}
