package xyz.robinjoon.agentdocs.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.agentdocs.application.model.ActivityActor
import xyz.robinjoon.agentdocs.application.model.ActivityEntry
import xyz.robinjoon.agentdocs.application.model.ActivityQuery
import xyz.robinjoon.agentdocs.application.model.ActivityRecord
import xyz.robinjoon.agentdocs.application.model.ActivitySubject
import xyz.robinjoon.agentdocs.application.port.output.ActivityCatalog
import xyz.robinjoon.agentdocs.application.port.output.ActivityReporter
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ExposedActivityLog :
    ActivityReporter,
    ActivityCatalog {
    override fun record(record: ActivityRecord) {
        ActivitiesTable.insert {
            it[kind] = record.kind
            it[actorKind] = record.actor.kind
            it[actorUserId] = record.actor.userId
            it[actorLogin] = record.actor.login
            it[actorConnectionId] = record.actor.connectionId
            it[actorClientName] = record.actor.clientName
            it[spaceId] = record.subject.spaceId
            it[membershipId] = record.subject.membershipId
            it[targetConnectionId] = record.subject.connectionId
            it[documentId] = record.subject.documentId
            it[threadId] = record.subject.threadId
            it[revision] = record.subject.revision
            it[summary] = record.summary
            it[occurredAt] = record.at.atOffset(ZoneOffset.UTC)
            it[createdCommentId] = record.createdCommentId
        }
    }

    override fun redactCommentExcerpt(commentId: UUID) {
        ActivitiesTable.update({
            (ActivitiesTable.kind inList listOf("thread.opened", "comment.added")) and
                ((ActivitiesTable.createdCommentId eq commentId) or (ActivitiesTable.legacyExcerptCommentId eq commentId))
        }) { it[summary] = "삭제된 댓글" }
    }

    override fun pruneBefore(cutoff: Instant): Int = ActivitiesTable.deleteWhere { occurredAt less cutoff.atOffset(ZoneOffset.UTC) }

    override fun find(query: ActivityQuery): List<ActivityEntry> {
        if (query.spaceIds?.isEmpty() == true) return emptyList()
        val select = ActivitiesTable.selectAll()
        query.spaceIds?.let { spaces ->
            select.andWhere { (ActivitiesTable.spaceId inList spaces) and ActivitiesTable.membershipId.isNull() }
        }
        query.filter.since?.let { since -> select.andWhere { ActivitiesTable.occurredAt greater since.atOffset(ZoneOffset.UTC) } }
        query.filter.kind?.let { kind -> select.andWhere { ActivitiesTable.kind eq kind } }
        query.filter.actorKind?.let { actorKind -> select.andWhere { ActivitiesTable.actorKind eq actorKind } }
        if (query.hiddenDocuments.isNotEmpty()) {
            select.andWhere { ActivitiesTable.documentId.isNull() or (ActivitiesTable.documentId notInList query.hiddenDocuments) }
        }
        query.afterId?.let { after -> select.andWhere { ActivitiesTable.id greater after } }
        val order = if (query.oldestFirst) SortOrder.ASC else SortOrder.DESC
        return select.orderBy(ActivitiesTable.id to order).limit(query.limit).map { it.toEntry() }
    }

    private fun ResultRow.toEntry(): ActivityEntry {
        val actor =
            ActivityActor(
                this[ActivitiesTable.actorKind],
                this[ActivitiesTable.actorUserId],
                this[ActivitiesTable.actorLogin],
                this[ActivitiesTable.actorConnectionId],
                this[ActivitiesTable.actorClientName],
            )
        val subject =
            ActivitySubject(
                this[ActivitiesTable.spaceId],
                this[ActivitiesTable.documentId],
                this[ActivitiesTable.threadId],
                this[ActivitiesTable.revision],
                this[ActivitiesTable.membershipId],
                this[ActivitiesTable.targetConnectionId],
            )
        val record =
            ActivityRecord(
                this[ActivitiesTable.kind],
                actor,
                subject,
                this[ActivitiesTable.summary],
                this[ActivitiesTable.occurredAt].toInstant(),
                this[ActivitiesTable.createdCommentId],
            )
        return ActivityEntry(this[ActivitiesTable.id], record)
    }
}
