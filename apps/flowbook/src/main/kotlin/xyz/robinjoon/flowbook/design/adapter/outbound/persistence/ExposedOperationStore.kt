package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.vendors.ForUpdateOption.PostgreSQL
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.port.output.DoneOperation
import xyz.robinjoon.flowbook.design.application.port.output.OperationStore
import java.time.Instant
import java.time.ZoneOffset

class ExposedOperationStore : OperationStore {
    // 같은 키를 넣은 트랜잭션이 끝나지 않았으면 데이터베이스가 여기서 기다리게 한다.
    override fun claim(
        requester: String,
        mark: RequestMark,
        at: Instant,
    ): DoneOperation? {
        val inserted =
            OperationsTable.insertIgnore {
                it[this.requester] = requester
                it[opId] = mark.opId
                it[fingerprint] = mark.fingerprint
                it[createdAt] = at.atOffset(ZoneOffset.UTC)
            }
        return if (inserted.insertedCount == 1) null else done(requester, mark.opId)
    }

    private fun done(
        requester: String,
        opId: String,
    ): DoneOperation =
        OperationsTable
            .select(OperationsTable.fingerprint, OperationsTable.result)
            .where { (OperationsTable.requester eq requester) and (OperationsTable.opId eq opId) }
            .single()
            .let { DoneOperation(it[OperationsTable.fingerprint], ReceiptJson.read(checkNotNull(it[OperationsTable.result]))) }

    override fun forget(
        before: Instant,
        limit: Int,
    ) {
        val old =
            OperationsTable
                .select(OperationsTable.requester, OperationsTable.opId)
                .where { OperationsTable.createdAt less before.atOffset(ZoneOffset.UTC) }
                .orderBy(OperationsTable.createdAt)
                .limit(limit)
                .forUpdate(PostgreSQL.ForUpdate(PostgreSQL.MODE.SKIP_LOCKED))
                .map { it[OperationsTable.requester] to it[OperationsTable.opId] }
        if (old.isNotEmpty()) OperationsTable.deleteWhere { (requester to opId) inList old }
    }

    override fun complete(
        requester: String,
        mark: RequestMark,
        receipt: Receipt,
    ) {
        OperationsTable.update({ (OperationsTable.requester eq requester) and (OperationsTable.opId eq mark.opId) }) {
            it[result] = ReceiptJson.write(receipt)
        }
    }
}
