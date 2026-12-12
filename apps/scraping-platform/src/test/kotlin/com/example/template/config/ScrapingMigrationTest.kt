package com.example.template.config

import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.util.UUID

class ScrapingMigrationTest {
    @Test
    fun `a fresh database applies the released history and a second startup preserves its data`() {
        val source = DriverManagerDataSource("jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL", "sa", "")
        val flyway = Flyway.configure().dataSource(source).load()
        // Keep this in-memory database alive across both migrations, then drop it with the last connection.
        source.connection.use {
            val first = flyway.migrate()
            assertThat(first.migrationsExecuted).isEqualTo(8)
            assertThat(first.migrations.map { it.version }).containsExactly("1", "2", "3", "4", "5", "6", "7", "8")
            assertThat(flyway.info().applied().map { it.checksum })
                .containsExactly(-226290186, -1138626716, -1238978682, 687398221, -999299777, 1998060361, 1511604180, 1519187479)

            val jdbc = JdbcTemplate(source)
            val id = UUID.randomUUID()
            jdbc.update("INSERT INTO todos (id, title, created_at) VALUES (?, 'legacy', CURRENT_TIMESTAMP)", id)
            jdbc.update("INSERT INTO homelab_adapters (id, slug, active, versions) VALUES (?, 'active', TRUE, '[]')", id.toString())

            assertThat(flyway.migrate().migrationsExecuted).isZero()
            assertThat(jdbc.queryForObject("SELECT title FROM todos WHERE id = ?", String::class.java, id)).isEqualTo("legacy")
            assertThat(jdbc.queryForObject("SELECT slug FROM homelab_adapters WHERE id = ?", String::class.java, id.toString()))
                .isEqualTo("active")
        }
    }
}
