package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.leftJoin
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import java.util.UUID

class ExposedAgentAccountRepository : AgentAccountRepository {
    override fun lock(user: UserId) {
        UsersTable
            .selectAll()
            .where { UsersTable.id eq user.value }
            .forUpdate()
            .single()
    }

    override fun list(user: UserId): List<AgentAccount> = rows(user).groupBy { it[AgentAccountsTable.id] }.values.map(::accountOf)

    override fun find(
        user: UserId,
        key: String,
    ): AgentAccount? {
        val rows = rows(user).andWhere { AgentClientsTable.key eq key }.toList()
        return rows.takeIf { it.isNotEmpty() }?.let(::accountOf)
    }

    private fun rows(user: UserId) =
        AgentAccountsTable
            .innerJoin(AgentClientsTable, { id }, { account })
            .leftJoin(AgentSpacesTable, { AgentAccountsTable.id }, { account })
            .selectAll()
            .where { AgentAccountsTable.user eq user.value }

    private fun accountOf(rows: List<ResultRow>): AgentAccount {
        val first = rows.first()
        val spaces =
            rows
                .mapNotNull { row ->
                    row.getOrNull(AgentSpacesTable.space)?.let { it to row[AgentSpacesTable.scope] }
                }.toMap()
        return AgentAccount(
            first[AgentAccountsTable.id],
            UserId(first[AgentAccountsTable.user]),
            first[AgentAccountsTable.name],
            rows.map { it[AgentClientsTable.key] }.toSet(),
            AccountGrant(spaces),
        )
    }

    override fun add(account: AgentAccount) {
        AgentAccountsTable.insert {
            it[id] = account.id
            it[user] = account.user.value
            it[name] = account.name
            it[library] = false
        }
        AgentClientsTable.insert {
            it[user] = account.user.value
            it[key] = account.clients.single()
            it[AgentClientsTable.account] = account.id
        }
        writeSpaces(account.id, account.grant)
    }

    override fun save(
        account: AgentAccount,
        grant: AccountGrant,
    ) {
        val stored =
            AgentAccountsTable
                .select(AgentAccountsTable.id)
                .where { (AgentAccountsTable.id eq account.id) and (AgentAccountsTable.user eq account.user.value) }
        check(stored.count() == 1L) { "Agent account to change does not exist: ${account.id}" }
        AgentSpacesTable.deleteWhere { AgentSpacesTable.account eq account.id }
        writeSpaces(account.id, grant)
    }

    private fun writeSpaces(
        id: UUID,
        grant: AccountGrant,
    ) {
        AgentSpacesTable.batchInsert(grant.spaces.entries, shouldReturnGeneratedValues = false) { entry ->
            this[AgentSpacesTable.account] = id
            this[AgentSpacesTable.space] = entry.key
            this[AgentSpacesTable.scope] = entry.value
        }
    }

    override fun attach(
        target: AgentAccount,
        client: String,
    ) {
        AgentClientsTable.insert {
            it[user] = target.user.value
            it[key] = client
            it[account] = target.id
        }
    }
}
