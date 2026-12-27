package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.QueryBuilder
import org.jetbrains.exposed.v1.core.ResultRow
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.thread.Anchor
import xyz.robinjoon.flowbook.design.domain.thread.Author
import xyz.robinjoon.flowbook.design.domain.thread.Comment
import xyz.robinjoon.flowbook.design.domain.thread.CommentId
import xyz.robinjoon.flowbook.design.domain.thread.Talk
import xyz.robinjoon.flowbook.design.domain.thread.Thread
import xyz.robinjoon.flowbook.design.domain.thread.ThreadId
import xyz.robinjoon.flowbook.design.domain.thread.ThreadSnapshot
import xyz.robinjoon.flowbook.design.domain.thread.ThreadStatus
import java.time.OffsetDateTime
import java.util.UUID

/** 스레드 한 줄을 댓글까지 한 번에 읽는다. */
internal object ThreadRows {
    val columns: List<Expression<*>> = ThreadsTable.columns + ThreadComments

    fun read(row: ResultRow): Thread =
        Thread.restore(
            ThreadSnapshot(
                id = ThreadId(row[ThreadsTable.id]),
                flow = FlowId(row[ThreadsTable.flow]),
                anchor =
                    Anchor(
                        row[ThreadsTable.version],
                        row[ThreadsTable.node]?.let(::NodeId),
                        row[ThreadsTable.element]?.let(::ElementId),
                    ),
                byAgent = row[ThreadsTable.byAgent],
                talk =
                    Talk(
                        status = ThreadStatus.valueOf(row[ThreadsTable.status]),
                        comments = storedJson.readTree(row[ThreadComments]).values().map(::comment),
                        answers = row[ThreadsTable.answers],
                        changedAt = row[ThreadsTable.changedAt].toInstant(),
                    ),
            ),
        )

    private fun comment(json: JsonNode) =
        Comment(
            id = CommentId(UUID.fromString(json.text("id"))),
            author = Author(json.text("key"), json.text("author"), json.filled("client")),
            body = json.text("body"),
            at = OffsetDateTime.parse(json.text("at")).toInstant(),
            editedAt = json.filled("edited")?.let { OffsetDateTime.parse(it).toInstant() },
        )

    private fun JsonNode.filled(name: String): String? = get(name)?.takeUnless { it.isNull }?.asString()
}

/**
 * 스레드의 댓글을 차례대로 담은 JSON 글.
 *
 * 댓글을 조인하면 함께 읽는 흐름의 본문이 댓글 수만큼 되풀이된다. 스레드마다 한 줄로 모은다.
 */
internal object ThreadComments : Expression<String>() {
    override fun toQueryBuilder(queryBuilder: QueryBuilder) {
        queryBuilder.append(
            "(SELECT json_agg(json_build_object('id', c.id, 'key', c.author_key, 'author', c.author, 'client', c.client, " +
                "'body', c.body, 'at', c.created_at, 'edited', c.edited_at) ORDER BY c.position)::text " +
                "FROM comments c WHERE c.thread_id = threads.id)",
        )
    }
}
