package homelab.testing.postgres

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.api.FlywayException
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import java.sql.SQLException

class MigratedPostgresDatabaseTest {
    @Test
    fun `a failed statement still removes the fixture database`() {
        val database = MigratedPostgresDatabase()
        val failure = assertThrows<SQLException> { database.use { it.execute("SELECT 1 / 0") } }

        assertThat(failure.sqlState).isEqualTo("22012")
        val missingDatabase = assertThrows<SQLException> { database.execute("SELECT 1") }
        assertThat(missingDatabase.sqlState).isEqualTo("3D000")
    }

    // No other test may create or drop a database between the two catalog reads.
    @Test
    @ResourceLock(Resources.GLOBAL)
    fun `an invalid initial migration target leaves no database behind`() {
        MigratedPostgresDatabase().use { observer ->
            val before = databaseNames(observer)
            assertThat(before).contains("postgres")
            assertThrows<FlywayException> { MigratedPostgresDatabase(target = "invalid") }
            assertThat(databaseNames(observer)).isEqualTo(before)
        }
    }

    private fun databaseNames(observer: MigratedPostgresDatabase) =
        observer.inTransaction {
            TransactionManager.current().exec("SELECT datname FROM pg_database ORDER BY datname") { rows ->
                buildList {
                    while (rows.next()) {
                        add(rows.getString(1))
                    }
                }
            }
        }
}
