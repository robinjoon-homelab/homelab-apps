package homelab.testing.h2

import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.sql.DriverManager
import java.util.UUID

// Flyway reads migrations from the consuming test's classpath.
class MigratedH2Database(
    target: String = LATEST,
    postgresqlMode: Boolean = true,
) : AutoCloseable {
    private val dataSource =
        HikariDataSource().apply {
            val mode = if (postgresqlMode) ";MODE=PostgreSQL" else ""
            jdbcUrl = "jdbc:h2:mem:adapter-${UUID.randomUUID()}$mode;DB_CLOSE_DELAY=-1"
            username = "sa"
            password = ""
            maximumPoolSize = 2
        }

    private val database =
        runCatching {
            migrate(target)
            Database.connect(dataSource, databaseConfig = DatabaseConfig { defaultMaxAttempts = 1 })
        }.onFailure { shutdown() }.getOrThrow()

    fun migrate(target: String = LATEST) {
        Flyway
            .configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .target(target)
            .load()
            .migrate()
    }

    fun <T> inTransaction(block: () -> T): T = transaction(database) { block() }

    fun execute(sql: String) {
        dataSource.connection.use { connection ->
            connection.createStatement().use { it.execute(sql) }
        }
    }

    override fun close() {
        try {
            TransactionManager.closeAndUnregister(database)
        } finally {
            shutdown()
        }
    }

    // DB_CLOSE_DELAY=-1 outlives the pool. SHUTDOWN invalidates its connection, so use a separate one.
    private fun shutdown() {
        dataSource.close()
        DriverManager.getConnection(dataSource.jdbcUrl, "sa", "").use { connection ->
            connection.createStatement().use { it.execute("SHUTDOWN") }
        }
    }

    private companion object {
        const val LATEST = "latest"
    }
}
