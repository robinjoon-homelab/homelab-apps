package xyz.robinjoon.tosstrading.trading.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.Monitor
import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.application.port.output.PaperAccountRepository
import xyz.robinjoon.tosstrading.trading.domain.account.Balance
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset.UTC

private object Accounts : Table("paper_account") {
    val id = integer("id")
    val revision = long("revision")
    val keys = text("encrypted_credentials").nullable()
    val connectedAt = timestampWithTimeZone("connected_at").nullable()
    val nextCheckAt = timestampWithTimeZone("next_check_at").nullable()
    val state = text("account_state").nullable()

    override val primaryKey = PrimaryKey(id)
}

private object Events : Table("paper_event") {
    val revision = long("revision")
    val occurredAt = timestampWithTimeZone("occurred_at")
    val details = text("details")

    override val primaryKey = PrimaryKey(revision)
}

// 시세 조회 전후로 DB 잠금을 유지하지 않고 같은 버전의 판단만 한 번 커밋한다.
class ExposedPaperAccountRepository(
    private val mapper: ObjectMapper,
) : PaperAccountRepository {
    override fun read(): AccountSnapshot = snapshot(Accounts.selectAll().single())

    override fun lock(): AccountSnapshot = snapshot(Accounts.selectAll().forUpdate().single())

    override fun claim(
        now: Instant,
        retryAfter: Instant,
    ): AccountSnapshot? {
        require(retryAfter > now)
        val row =
            Accounts
                .selectAll()
                .where { Accounts.nextCheckAt lessEq now.atOffset(UTC) }
                .forUpdate()
                .singleOrNull() ?: return null
        val claimed = snapshot(row).copy(nextCheckAt = retryAfter)
        check(save(claimed, null))
        return claimed.copy(revision = claimed.revision + 1)
    }

    override fun save(
        snapshot: AccountSnapshot,
        event: TradingEvent?,
    ): Boolean {
        val nextRevision = snapshot.revision + 1
        val updated =
            Accounts.update({ Accounts.revision eq snapshot.revision }) {
                it[revision] = nextRevision
                it[keys] = snapshot.keys?.envelope
                it[connectedAt] = snapshot.connectedAt?.atOffset(UTC)
                it[nextCheckAt] = snapshot.nextCheckAt?.atOffset(UTC)
                it[state] = mapper.writeValueAsString(snapshot.stored())
            }
        if (updated == 0) return false
        if (event != null) {
            Events.insert {
                it[revision] = nextRevision
                it[occurredAt] = event.at.atOffset(UTC)
                it[details] = mapper.writeValueAsString(event)
            }
        }
        return true
    }

    override fun history(throughRevision: Long): List<TradingEvent> =
        Events
            .selectAll()
            .where { Events.revision lessEq throughRevision }
            .orderBy(Events.revision to SortOrder.DESC)
            .limit(100)
            .map { mapper.readValue(it[Events.details], TradingEvent::class.java) }

    private fun snapshot(row: ResultRow): AccountSnapshot {
        val json = row[Accounts.state] ?: return AccountSnapshot(0, PaperAccount.create())
        val state = mapper.readValue(json, StoredAccount::class.java)
        return AccountSnapshot(
            row[Accounts.revision],
            PaperAccount.restore(state.balance, state.limit, state.running, state.decidedOn),
            row[Accounts.keys]?.let(::SealedKeys),
            row[Accounts.connectedAt]?.toInstant(),
            row[Accounts.nextCheckAt]?.toInstant(),
            state.monitor,
        )
    }
}

private data class StoredAccount(
    val balance: Balance,
    val limit: BigDecimal,
    val running: Boolean,
    val decidedOn: LocalDate?,
    val monitor: Monitor,
)

private fun AccountSnapshot.stored() = StoredAccount(account.balance, account.limit, account.running, account.decidedOn, monitor)
