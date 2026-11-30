package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import org.slf4j.LoggerFactory
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.Properties

class JdbcPostgresGateway(
    private val secret: (String) -> String?,
) : PostgresGateway {
    override fun verify(settings: OutputSettings) {
        val connection =
            try {
                open(settings.connection)
            } catch (failure: SQLException) {
                throw AdapterRuleViolation("output.connection.host", "PostgreSQL 연결, DB 이름과 자격을 확인하세요.", failure)
            }
        try {
            connection.use { verifyTarget(it, settings) }
        } catch (failure: SQLException) {
            throw AdapterRuleViolation("output.table", "테이블, 컬럼 매핑과 INSERT 권한을 확인하세요.", failure)
        }
    }

    override fun insert(delivery: Delivery): Boolean =
        try {
            open(delivery.settings.connection).use { connection ->
                connection.prepareStatement(insertSql(delivery.settings)).use { statement ->
                    statement.setString(1, delivery.payload)
                    statement.executeUpdate() == 1
                }
            }
        } catch (failure: SQLException) {
            log.warn("PostgreSQL delivery {} will retry (SQL state {})", delivery.id, failure.sqlState)
            false
        } catch (failure: AdapterRuleViolation) {
            log.warn("PostgreSQL delivery {} will retry; check {}", delivery.id, failure.field)
            false
        }

    private fun open(settings: PostgresConnection): Connection {
        val password =
            secret(settings.passwordEnv)
                ?: throw AdapterRuleViolation("output.connection.passwordEnv", "서버에 해당 PostgreSQL 비밀 참조를 설정하세요.")
        val url = "jdbc:postgresql://${settings.host}:${settings.port}/${settings.database}"
        val properties = Properties()
        properties.setProperty("user", settings.user)
        properties.setProperty("password", password)
        properties.setProperty("sslmode", if (settings.tls) "verify-full" else "disable")
        properties.setProperty("connectTimeout", "4")
        properties.setProperty("socketTimeout", "5")
        return DriverManager.getConnection(url, properties)
    }

    private fun verifyTarget(
        connection: Connection,
        settings: OutputSettings,
    ) {
        connection.prepareStatement("EXPLAIN ${insertSql(settings)}").use {
            it.setString(1, "{}")
            it.executeQuery().close()
        }
    }

    private fun insertSql(settings: OutputSettings): String {
        val target = "${identifier(settings.schema)}.${identifier(settings.table)}"
        val columns = settings.columns.joinToString(", ") { identifier(it.column) }
        val values = settings.columns.joinToString(", ") { "mapped.${identifier(it.column)}" }
        return "INSERT INTO $target ($columns) SELECT $values " +
            "FROM pg_catalog.json_populate_record(NULL::$target, CAST(? AS json)) AS mapped"
    }

    private fun identifier(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    private companion object {
        val log = LoggerFactory.getLogger(JdbcPostgresGateway::class.java)
    }
}
