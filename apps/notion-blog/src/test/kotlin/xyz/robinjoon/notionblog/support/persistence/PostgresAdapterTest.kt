package xyz.robinjoon.notionblog.support.persistence

import homelab.testing.postgres.MigratedPostgresDatabase
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
abstract class PostgresAdapterTest {
    protected val database = MigratedPostgresDatabase()

    @AfterEach
    fun closeDatabase() = database.close()
}
