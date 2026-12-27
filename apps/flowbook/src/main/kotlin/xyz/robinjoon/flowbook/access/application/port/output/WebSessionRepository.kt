package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.session.WebSession
import java.time.Instant

interface WebSessionRepository {
    fun add(session: WebSession)

    fun update(session: WebSession)

    fun find(hash: TokenHash): WebSession?

    fun delete(hash: TokenHash)

    fun deleteUnusedSince(cutoff: Instant)
}
