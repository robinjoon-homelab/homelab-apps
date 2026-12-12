package com.example.template.homelab.adapter.outbound.persistence

import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import java.sql.Connection

// Reuse the fixture's transaction so LOCK and INSERT run on the same connection. Exposed owns its lifetime.
internal fun fixtureJdbc(): JdbcTemplate {
    val connection = TransactionManager.current().connection.connection as Connection
    return JdbcTemplate(SingleConnectionDataSource(connection, true))
}
