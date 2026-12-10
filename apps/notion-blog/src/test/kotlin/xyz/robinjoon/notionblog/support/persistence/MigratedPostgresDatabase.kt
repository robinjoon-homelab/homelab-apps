package xyz.robinjoon.notionblog.support.persistence

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID
import javax.sql.DataSource

class MigratedPostgresDatabase(
    target: String = "latest",
) : AutoCloseable {
    private val name = "adapter_" + UUID.randomUUID().toString().replace("-", "")
    private val dataSource = server.getDatabase("postgres", name)
    private val database: Database

    init {
        server.postgresDatabase.execute("CREATE DATABASE $name")
        database =
            runCatching {
                migrate(target)
                Database.connect(dataSource, databaseConfig = DatabaseConfig { defaultMaxAttempts = 1 })
            }.onFailure { dropDatabase() }.getOrThrow()
    }

    fun migrate(target: String = "latest") {
        Flyway
            .configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .target(target)
            .load()
            .migrate()
    }

    fun <T> inTransaction(block: () -> T): T = transaction(database) { block() }

    fun execute(sql: String) = dataSource.execute(sql)

    override fun close() {
        try {
            TransactionManager.closeAndUnregister(database)
        } finally {
            dropDatabase()
        }
    }

    private fun dropDatabase() = server.postgresDatabase.execute("DROP DATABASE IF EXISTS $name WITH (FORCE)")

    private companion object {
        // initdb is shared across tests, but every fixture owns its database. Zonky stops the server on JVM exit.
        val server: EmbeddedPostgres by lazy {
            EmbeddedPostgres
                .builder()
                .setServerConfig("listen_addresses", "localhost")
                .setServerConfig("unix_socket_directories", "")
                .start()
        }
    }
}

private fun DataSource.execute(sql: String) {
    connection.use { connection -> connection.createStatement().use { it.execute(sql) } }
}
