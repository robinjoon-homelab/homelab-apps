package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.access.application.port.output.WebSessionRepository
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Instant

class ExposedWebSessionRepository : WebSessionRepository {
    override fun add(session: WebSession) {
        WebSessionsTable.insert {
            it[tokenHash] = session.tokenHash.value
            it[login] = session.login
            it[startedAt] = session.startedAt.utc()
            it[lastUsedAt] = session.lastUsedAt.utc()
        }
    }

    override fun update(session: WebSession) {
        WebSessionsTable.update({ WebSessionsTable.tokenHash eq session.tokenHash.value }) { it[lastUsedAt] = session.lastUsedAt.utc() }
    }

    override fun find(hash: TokenHash): WebSession? =
        WebSessionsTable
            .selectAll()
            .where { WebSessionsTable.tokenHash eq hash.value }
            .singleOrNull()
            ?.let {
                WebSession.restore(
                    TokenHash(it[WebSessionsTable.tokenHash]),
                    it[WebSessionsTable.login],
                    it[WebSessionsTable.startedAt].toInstant(),
                    it[WebSessionsTable.lastUsedAt].toInstant(),
                )
            }

    override fun delete(hash: TokenHash) {
        WebSessionsTable.deleteWhere { tokenHash eq hash.value }
    }

    override fun deleteUnusedSince(cutoff: Instant) {
        WebSessionsTable.deleteWhere { lastUsedAt less cutoff.utc() }
    }
}
