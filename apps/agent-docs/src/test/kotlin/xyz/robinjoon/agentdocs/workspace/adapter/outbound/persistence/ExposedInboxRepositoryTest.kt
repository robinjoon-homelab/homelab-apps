package xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.agent
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.at
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.document
import xyz.robinjoon.agentdocs.workspace.adapter.outbound.persistence.PersistenceFixtures.space
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.SpaceScope
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.inbox.InboxItem
import xyz.robinjoon.agentdocs.workspace.domain.inbox.InboxItemId
import xyz.robinjoon.agentdocs.workspace.domain.inbox.InboxKind
import xyz.robinjoon.agentdocs.workspace.domain.inbox.InboxRecipient
import xyz.robinjoon.agentdocs.workspace.domain.inbox.Notice
import xyz.robinjoon.agentdocs.workspace.domain.inbox.NoticeTarget
import xyz.robinjoon.agentdocs.workspace.domain.thread.CommentId
import xyz.robinjoon.agentdocs.workspace.domain.thread.ThreadId
import java.util.UUID

class ExposedInboxRepositoryTest {
    private val database = MigratedH2Database()
    private val repository = ExposedInboxRepository()
    private val robin = UUID.fromString("11111111-1111-4111-8111-111111111111")

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `items round trip, list newest first, and count and mark only unread ones of the person who claimed them`() {
        val older = item("robin", 0)
        val newer = item("robin", 60)
        val someoneElses = item("octocat", 30)
        database.inTransaction { repository.addAll(listOf(older, newer, someoneElses)) }
        database.inTransaction { repository.update(requireNotNull(older.markRead(at.plusSeconds(90)))) }

        assertThat(database.inTransaction { repository.claim("robin", robin) }).isEqualTo(2)
        assertThat(
            database
                .inTransaction {
                    repository.list(robin, false, 10, SpaceScope.AllSpaces)
                }.map { it.id },
        ).containsExactly(newer.id, older.id)
        assertThat(
            database.inTransaction { repository.list(robin, true, 10, SpaceScope.AllSpaces) }.map { it.id },
        ).containsExactly(newer.id)
        assertThat(database.inTransaction { repository.findById(newer.id) }?.recipient).isEqualTo(InboxRecipient("robin", robin))
        assertThat(database.inTransaction { repository.countUnread(robin, SpaceScope.AllSpaces) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.markAllRead(robin, at.plusSeconds(120), SpaceScope.AllSpaces) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.countUnread(UUID.randomUUID(), SpaceScope.AllSpaces) }).isZero()
    }

    @Test
    fun `claimed items stay with the person after their login changes and new ones join them`() {
        val beforeRename = item("robin", 0)
        database.inTransaction { repository.addAll(listOf(beforeRename)) }
        database.inTransaction { repository.claim("robin", robin) }
        val afterRename = item("robin-renamed", 60)
        database.inTransaction { repository.addAll(listOf(afterRename)) }

        database.inTransaction { repository.claim("robin-renamed", robin) }

        assertThat(
            database.inTransaction { repository.list(robin, false, 10, SpaceScope.AllSpaces) }.map { it.id },
        ).containsExactly(afterRename.id, beforeRename.id)
    }

    @Test
    fun `space visibility filters before the cap and applies to unread and read actions`() {
        val visible = item("robin", 0)
        val hidden = item("robin", 10)
        val scope = SpaceScope.Listed(mapOf(visible.notice.target.spaceId to Permission.COMMENT))
        val emptyScope = SpaceScope.Listed(emptyMap())
        database.inTransaction {
            repository.addAll(listOf(visible, hidden))
            repository.claim("robin", robin)
        }

        assertThat(database.inTransaction { repository.list(robin, true, 1, scope) }.map { it.id }).containsExactly(visible.id)
        assertThat(database.inTransaction { repository.countUnread(robin, scope) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.countUnread(robin, emptyScope) }).isZero()
        assertThat(database.inTransaction { repository.findForRead(hidden.id, robin, scope) }).isNull()
        assertThat(database.inTransaction { repository.findForRead(visible.id, robin, scope) }?.id).isEqualTo(visible.id)
        assertThat(database.inTransaction { repository.markAllRead(robin, at, scope) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.list(robin, true, 1, SpaceScope.AllSpaces) }.map { it.id })
            .containsExactly(hidden.id)
    }

    @Test
    fun `items about ordinary documents are neither listed nor counted nor changed`() {
        val visible = item("robin", 0)
        val docs = database.inTransaction { insertSpace(space("docs")) }
        val ordinary = item("robin", 60, docs.id, database.inTransaction { insertOrdinaryDocument(docs.id, "old", "본문") })
        database.inTransaction { repository.addAll(listOf(visible, ordinary)) }

        assertThat(database.inTransaction { repository.claim("robin", robin) }).isEqualTo(1)
        database.inTransaction { InboxItemsTable.update({ InboxItemsTable.id eq ordinary.id.value }) { it[recipientUserId] = robin } }

        // 더 최근 항목이어도 개수를 자르기 전에 빠진다.
        assertThat(
            database.inTransaction { repository.list(robin, false, 1, SpaceScope.AllSpaces) }.map { it.id },
        ).containsExactly(visible.id)
        assertThat(database.inTransaction { repository.countUnread(robin, SpaceScope.AllSpaces) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.findForRead(ordinary.id, robin, SpaceScope.AllSpaces) }).isNull()
        assertThat(database.inTransaction { repository.markAllRead(robin, at, SpaceScope.AllSpaces) }).isEqualTo(1)
        assertThat(database.inTransaction { repository.findById(ordinary.id) }?.delivery).isEqualTo(ordinary.delivery)
    }

    private fun item(
        recipient: String,
        offset: Long,
    ): InboxItem {
        val document =
            database.inTransaction { insertDocument(document(insertSpace(space("inbox-${UUID.randomUUID()}")).id, "notes")) }
        return item(recipient, offset, document.spaceId, document.id)
    }

    private fun item(
        recipient: String,
        offset: Long,
        space: SpaceId,
        document: DocumentId,
    ): InboxItem {
        val target =
            NoticeTarget(
                space,
                document,
                ThreadId(UUID.randomUUID()),
                CommentId(UUID.randomUUID()),
            )
        return InboxItem.deliver(
            InboxItemId(UUID.randomUUID()),
            recipient,
            Notice.of(InboxKind.MENTION, target, agent, "Done, @robin"),
            at.plusSeconds(offset),
        )
    }
}
