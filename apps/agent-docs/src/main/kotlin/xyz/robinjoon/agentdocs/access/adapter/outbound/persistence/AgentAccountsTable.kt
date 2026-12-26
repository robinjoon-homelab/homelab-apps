package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope

internal object AgentAccountsTable : Table("agent_accounts") {
    val id = javaUUID("id")
    val user = javaUUID("user_id")
    val name = varchar("display_name", 100)

    // 없어진 전역 라이브러리 권한이다. 기본값이 없는 NOT NULL 열이라 새 계정을 넣을 때만 채우고, 읽거나 고치지 않는다.
    val library = bool("manage_global_library")

    override val primaryKey = PrimaryKey(id)
}

internal object AgentClientsTable : Table("agent_clients") {
    val user = javaUUID("user_id")
    val key = varchar("client_key", 500)
    val account = javaUUID("account_id")
    override val primaryKey = PrimaryKey(user, key)
}

internal object AgentSpacesTable : Table("agent_spaces") {
    val account = javaUUID("account_id")
    val space = javaUUID("space_id")
    val scope = enumerationByName("grant_scope", 10, ConnectionScope::class)
    override val primaryKey = PrimaryKey(account, space)
}
