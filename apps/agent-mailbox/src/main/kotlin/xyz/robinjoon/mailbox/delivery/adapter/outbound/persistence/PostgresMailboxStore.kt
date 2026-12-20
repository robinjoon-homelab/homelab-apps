package xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import tools.jackson.module.kotlin.jacksonObjectMapper
import xyz.robinjoon.mailbox.delivery.application.model.Post
import xyz.robinjoon.mailbox.delivery.application.model.Replay
import xyz.robinjoon.mailbox.delivery.application.model.Session
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

private object Gate : Table("mailbox_gate") {
    val id = integer("id")
}

private object Posts : Table("mailbox_post") {
    val seq = long("seq").autoIncrement()
    val id = varchar("id", 36)
    val channel = varchar("channel", 64)
    val root = varchar("root", 36)
    val maintenance = long("maintenance")
    val created = long("created")
    val externalKey = text("external_key").nullable()
    val due = long("due").nullable()
    val body = text("body")
}

private object SlackReceipts : Table("mailbox_slack_receipt") {
    val externalKey = text("external_key")
}

private object Recipients : Table("mailbox_recipient") {
    val agent = varchar("agent", 64)
    val item = varchar("item", 36)
    val postId = varchar("post_id", 36)
}

private object Replays : Table("mailbox_replay") {
    val scope = varchar("scope", 64)
    val fingerprint = varchar("fingerprint", 64)
    val created = long("created")
    val postId = varchar("post_id", 36).nullable()
    val response = text("response")
}

private object Sessions : Table("mailbox_session") {
    val ref = varchar("ref", 48)
    val registration = text("registration")
}

class PostgresMailboxStore : MailboxStore {
    private val mapper = jacksonObjectMapper()

    override fun lock() {
        Gate
            .selectAll()
            .where { Gate.id eq 1 }
            .forUpdate()
            .single()
    }

    private fun decode(body: String) = mapper.readValue(body, Post::class.java)

    override fun post(id: UUID) =
        Posts
            .selectAll()
            .where { Posts.id eq id.toString() }
            .singleOrNull()
            ?.let { decode(it[Posts.body]) }

    override fun recordExternal(key: String) = SlackReceipts.insertIgnore { it[externalKey] = key }.insertedCount == 1

    override fun external(key: String) =
        Posts
            .selectAll()
            .where { Posts.externalKey eq key }
            .singleOrNull()
            ?.let { decode(it[Posts.body]) }

    private val inbox = Posts.innerJoin(Recipients, { id }, { postId })

    override fun received(
        agent: String,
        id: UUID,
    ) = inbox
        .selectAll()
        .where { (Recipients.agent eq agent) and (Recipients.item eq id.toString()) }
        .singleOrNull()
        ?.let { decode(it[Posts.body]) }

    override fun addressed(agent: String) =
        inbox
            .selectAll()
            .where { Recipients.agent eq agent }
            .orderBy(Posts.seq)
            .map { decode(it[Posts.body]) }
            .distinctBy { it.id }

    override fun thread(root: UUID) =
        Posts
            .selectAll()
            .where { Posts.root eq root.toString() }
            .orderBy(Posts.seq)
            .map { decode(it[Posts.body]) }

    override fun channel(channel: String) =
        Posts
            .selectAll()
            .where { Posts.channel eq channel }
            .orderBy(Posts.seq)
            .map { decode(it[Posts.body]) }

    override fun maintenance(now: Long) = Posts.selectAll().where { Posts.maintenance lessEq now }.map { decode(it[Posts.body]) }

    override fun since(time: Long) = Posts.selectAll().where { Posts.created greaterEq time }.map { decode(it[Posts.body]) }

    override fun queued(time: Long) =
        Posts
            .selectAll()
            .where {
                Posts.due lessEq time
            }.orderBy(Posts.due)
            .orderBy(Posts.seq)
            .limit(1)
            .singleOrNull()
            ?.let { decode(it[Posts.body]) }

    private fun write(
        row: UpdateBuilder<*>,
        post: Post,
    ) {
        val slack = post.delivery.slack
        row[Posts.due] = post.delivery.due
        row[Posts.maintenance] = post.nextMaintenance()
        row[Posts.externalKey] = slack?.ts?.let { "${slack.team}:${slack.channel}:$it" }
        row[Posts.body] = mapper.writeValueAsString(post)
    }

    override fun save(post: Post) {
        val updated = Posts.update({ Posts.id eq post.id.toString() }) { write(it, post) }
        if (updated == 0) {
            Posts.insert {
                it[id] = post.id.toString()
                it[root] = post.route.root.toString()
                it[channel] = post.route.channel
                it[created] = post.created
                write(it, post)
            }
        }
        for (notice in post.delivery.notices) {
            Recipients.insertIgnore {
                it[agent] = notice.recipient.agent
                it[item] = notice.id.toString()
                it[postId] = post.id.toString()
            }
        }
    }

    override fun replay(scope: String) =
        Replays
            .selectAll()
            .where { Replays.scope eq scope }
            .singleOrNull()
            ?.let { mapper.readValue(it[Replays.response], Replay::class.java) }

    override fun remember(replay: Replay) {
        Replays.insert {
            it[scope] = replay.scope
            it[fingerprint] = replay.fingerprint
            it[created] = replay.created
            it[postId] = (replay.response.receipt?.id ?: replay.response.reservation?.id)?.toString()
            it[response] = mapper.writeValueAsString(replay)
        }
    }

    override fun fingerprint(value: Any): String {
        val hash = MessageDigest.getInstance("SHA-256")
        hash.update(value.javaClass.name.toByteArray())
        return HexFormat.of().formatHex(hash.digest(mapper.writeValueAsBytes(value)))
    }

    override fun sessions() = Sessions.selectAll().map { mapper.readValue(it[Sessions.registration], Session::class.java) }

    override fun register(sessions: List<Session>) {
        Sessions.deleteAll()
        for (session in sessions) {
            Sessions.insert {
                it[ref] = session.ref
                it[registration] = mapper.writeValueAsString(session)
            }
        }
    }

    override fun remove(
        ids: List<UUID>,
        before: Long,
    ) {
        Replays.deleteWhere { created less before }
        for (batch in ids.chunked(500)) {
            val keys = batch.map(UUID::toString)
            Replays.deleteWhere { postId inList keys }
            Posts.deleteWhere { id inList keys }
        }
    }
}
