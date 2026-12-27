package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.batchUpsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.design.application.port.output.ThreadRepository
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import java.time.ZoneOffset

class ExposedThreadRepository : ThreadRepository {
    override fun flowOf(id: ThreadId): FlowId? =
        ThreadsTable
            .select(ThreadsTable.flow)
            .where { ThreadsTable.id eq id.value }
            .singleOrNull()
            ?.let { FlowId(it[ThreadsTable.flow]) }

    override fun threadOf(id: CommentId): ThreadId? =
        CommentsTable
            .select(CommentsTable.thread)
            .where { CommentsTable.id eq id.value }
            .singleOrNull()
            ?.let { ThreadId(it[CommentsTable.thread]) }

    override fun find(id: ThreadId): Thread? =
        ThreadsTable
            .select(ThreadRows.columns)
            .where { ThreadsTable.id eq id.value }
            .singleOrNull()
            ?.let(ThreadRows::read)

    override fun ofFlow(flow: FlowId): List<Thread> =
        ThreadsTable
            .select(ThreadRows.columns)
            .where { ThreadsTable.flow eq flow.value }
            .orderBy(ThreadsTable.createdAt)
            .orderBy(ThreadsTable.id)
            .map(ThreadRows::read)

    override fun add(thread: Thread) {
        ThreadsTable.insert {
            it[id] = thread.id.value
            it[flow] = thread.flow.value
            it[version] = thread.anchor.version
            it[node] = thread.anchor.node?.value
            it[element] = thread.anchor.element?.value
            it[byAgent] = thread.byAgent
            it[createdAt] = thread.changedAt.atOffset(ZoneOffset.UTC)
            write(it, thread)
        }
        writeComments(thread)
        noticeChange(thread.flow)
    }

    override fun save(thread: Thread) {
        ThreadsTable.update({ ThreadsTable.id eq thread.id.value }) { write(it, thread) }
        val kept = thread.comments.map { it.id.value }
        CommentsTable.deleteWhere { (CommentsTable.thread eq thread.id.value) and (CommentsTable.id notInList kept) }
        writeComments(thread)
        noticeChange(thread.flow)
    }

    override fun remove(thread: Thread) {
        ThreadsTable.deleteWhere { ThreadsTable.id eq thread.id.value }
        noticeChange(thread.flow)
    }

    private fun write(
        row: UpdateBuilder<*>,
        thread: Thread,
    ) {
        row[ThreadsTable.status] = thread.status.name
        row[ThreadsTable.answers] = thread.answers
        row[ThreadsTable.changedAt] = thread.changedAt.atOffset(ZoneOffset.UTC)
    }

    private fun writeComments(thread: Thread) {
        CommentsTable.batchUpsert(thread.comments.withIndex()) { (index, comment) ->
            this[CommentsTable.id] = comment.id.value
            this[CommentsTable.thread] = thread.id.value
            this[CommentsTable.position] = index
            this[CommentsTable.authorKey] = comment.author.key
            this[CommentsTable.author] = comment.author.login
            this[CommentsTable.client] = comment.author.client
            this[CommentsTable.body] = comment.body
            this[CommentsTable.createdAt] = comment.at.atOffset(ZoneOffset.UTC)
            this[CommentsTable.editedAt] = comment.editedAt?.atOffset(ZoneOffset.UTC)
        }
    }

    private fun noticeChange(flow: FlowId) {
        FlowsTable.update({ FlowsTable.id eq flow.value }) { it[discussion] = discussion + 1 }
    }
}
