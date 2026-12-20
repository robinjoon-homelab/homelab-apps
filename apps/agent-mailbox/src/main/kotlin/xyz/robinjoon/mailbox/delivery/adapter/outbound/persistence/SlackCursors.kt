package xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence

import org.springframework.jdbc.core.JdbcTemplate
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackCursorStore
import java.util.UUID

class SlackCursors(
    private val jdbc: JdbcTemplate,
) : SlackCursorStore {
    override fun dispatchId(post: UUID): UUID =
        checkNotNull(
            jdbc.queryForObject(
                "insert into slack_dispatch(post_id, dispatch_id) values (?, ?) " +
                    "on conflict (post_id) do update set post_id = excluded.post_id returning dispatch_id",
                UUID::class.java,
                post.toString(),
                UUID.randomUUID(),
            ),
        )

    override fun track(
        scope: String,
        thread: String,
        since: String,
    ) {
        jdbc.update(
            "insert into slack_cursor(scope, thread_ts, checked_ts) values (?, ?, ?) on conflict do nothing",
            scope,
            thread,
            since,
        )
    }

    override fun positions(scope: String): Map<String, String> =
        jdbc
            .query(
                "select thread_ts, checked_ts from slack_cursor where scope = ? order by thread_ts",
                { row, _ -> row.getString(1) to row.getString(2) },
                scope,
            ).toMap()

    override fun advance(
        scope: String,
        thread: String,
        until: String,
    ) {
        jdbc.update(
            "update slack_cursor set checked_ts = ? where scope = ? and thread_ts = ? and checked_ts < ?",
            until,
            scope,
            thread,
            until,
        )
    }
}
