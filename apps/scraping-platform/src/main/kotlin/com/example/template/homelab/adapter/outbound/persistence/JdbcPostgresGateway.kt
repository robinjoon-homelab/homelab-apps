package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.PostgresCredentialRef
import org.slf4j.LoggerFactory
import java.security.cert.CertificateException
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.Properties
import javax.net.ssl.SSLException

class JdbcPostgresGateway(
    private val credentials: PostgresCredentialStore,
    private val secret: (String) -> String?,
) : PostgresGateway {
    override fun check(
        connection: PostgresConnection,
        reference: PostgresCredentialRef?,
        newPassword: String?,
    ) {
        val password = newPassword ?: storedPassword(connection, reference)
        try {
            open(connection, password).use {
                if (!it.isValid(5)) throw connectionError("host", "PostgreSQL 연결에 응답이 없습니다.")
            }
        } catch (failure: SQLException) {
            throw connectionProblem(failure)
        }
    }

    override fun verify(settings: OutputSettings) {
        val destination = settings.externalConnection()
        val password = storedPassword(destination, settings.credentialRef)
        val connection =
            try {
                open(destination, password)
            } catch (failure: SQLException) {
                throw connectionProblem(failure)
            }
        try {
            connection.use { verifyTarget(it, settings) }
        } catch (failure: SQLException) {
            val field =
                when (failure.sqlState) {
                    "3F000" -> "output.schema"
                    "42703" -> "output.columns"
                    else -> "output.table"
                }
            throw AdapterRuleViolation(field, "테이블, 컬럼 매핑과 INSERT 권한을 확인하세요.")
        }
    }

    override fun insert(delivery: Delivery): Boolean =
        try {
            val settings = delivery.settings
            val destination = settings.externalConnection()
            val password = storedPassword(destination, settings.credentialRef)
            open(destination, password).use { connection ->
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

    private fun storedPassword(
        connection: PostgresConnection,
        reference: PostgresCredentialRef?,
    ): String {
        val password = if (reference == null) connection.passwordEnv?.let(secret) else credentials.password(reference, connection)
        return password ?: throw connectionError("password", "이 대상과 계정에 유효한 등록 자격이 없습니다.")
    }

    private fun connectionProblem(failure: SQLException): AdapterRuleViolation {
        val tlsFailure = generateSequence<Throwable>(failure) { it.cause }.any { it is SSLException || it is CertificateException }
        if (tlsFailure || failure.message.orEmpty().contains("SSL", ignoreCase = true)) {
            return connectionError("tls", "TLS 인증서, 신뢰 체인과 호스트 이름을 확인하세요.")
        }
        return when (failure.sqlState) {
            "3D000" -> connectionError("database", "데이터베이스 이름과 존재 여부를 확인하세요.")
            "28P01" -> connectionError("password", "DB 비밀번호를 확인하세요.")
            "28000" -> connectionError("user", "DB 사용자와 접속 권한을 확인하세요.")
            else -> connectionError("host", "PostgreSQL 호스트와 포트에 연결할 수 없습니다.")
        }
    }

    private fun connectionError(
        field: String,
        message: String,
    ): AdapterRuleViolation = AdapterRuleViolation("output.connection.$field", message)

    private fun open(
        settings: PostgresConnection,
        password: String,
    ): Connection {
        val url = "jdbc:postgresql://${settings.host}:${settings.port}/${settings.database}"
        val properties = Properties()
        properties.setProperty("user", settings.user)
        properties.setProperty("password", password)
        val sslMode =
            when (settings.tls) {
                true -> "verify-full"
                false -> "disable"
                null -> "prefer"
            }
        properties.setProperty("sslmode", sslMode)
        properties.setProperty("connectTimeout", "4")
        properties.setProperty("socketTimeout", "5")
        return DriverManager.getConnection(url, properties)
    }

    private fun verifyTarget(
        connection: Connection,
        settings: OutputSettings,
    ) {
        val available = mutableSetOf<String>()
        val sql =
            "SELECT attname FROM pg_catalog.pg_attribute " +
                "WHERE attrelid = pg_catalog.to_regclass(?) AND attnum > 0 AND NOT attisdropped"
        connection.prepareStatement(sql).use { statement ->
            statement.setString(1, "${identifier(settings.schema)}.${identifier(settings.table)}")
            val rows = statement.executeQuery()
            while (rows.next()) available.add(rows.getString(1))
        }
        if (available.isNotEmpty()) {
            val index = settings.columns.indexOfFirst { it.column !in available }
            if (index >= 0) throw AdapterRuleViolation("output.columns.$index.column", "대상 테이블에 없는 컬럼입니다.")
        }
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
