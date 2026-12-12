package homelab.testing.h2

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

class MigratedH2DatabaseTest {
    @Test
    fun `independent databases keep their own modes rows and migration targets`() {
        MigratedH2Database(target = "1").use { postgres ->
            postgres.execute("INSERT INTO fixture VALUES (1)")
            MigratedH2Database(postgresqlMode = false).use { regular ->
                assertThat(mode(postgres)).isEqualTo("PostgreSQL")
                assertThat(mode(regular)).isEqualTo("REGULAR")
                regular.execute("INSERT INTO fixture VALUES (1, 'local')")
                assertThat(label(regular)).isEqualTo("local")
            }
            postgres.migrate()
            assertThat(label(postgres)).isEqualTo("upgraded")
        }
    }

    @Test
    fun `closing after a failed statement removes the in-memory database`() {
        val db = MigratedH2Database()
        val url = db.inTransaction { (TransactionManager.current().connection.connection as Connection).metaData.url }
        assertThrows<SQLException> { db.use { it.execute("SELECT 1 / 0") } }
        val missing = assertThrows<SQLException> { DriverManager.getConnection("$url;IFEXISTS=TRUE", "sa", "").close() }
        assertThat(missing.errorCode).isEqualTo(90146)
    }

    private fun mode(db: MigratedH2Database) =
        db.inTransaction {
            TransactionManager.current().exec("SELECT SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME = 'MODE'") {
                check(it.next())
                it.getString(1)
            }
        }

    private fun label(db: MigratedH2Database) =
        db.inTransaction {
            TransactionManager.current().exec("SELECT label FROM fixture WHERE id = 1") {
                check(it.next())
                it.getString(1)
            }
        }
}
