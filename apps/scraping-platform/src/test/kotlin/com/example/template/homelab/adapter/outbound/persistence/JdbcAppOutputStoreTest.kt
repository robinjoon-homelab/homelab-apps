package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import com.example.template.homelab.domain.adapter.APP_OUTPUT_SCHEMA
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AppColumnType
import com.example.template.homelab.domain.adapter.AppOutputColumn
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.ColumnMapping
import com.example.template.homelab.domain.adapter.MappingSource
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.OutputSource
import homelab.testing.postgres.MigratedPostgresDatabase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

class JdbcAppOutputStoreTest {
    private val db = MigratedPostgresDatabase()
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val table =
        AppOutputTable(
            "readings",
            listOf(
                AppOutputColumn("id", AppColumnType.BIGSERIAL),
                AppOutputColumn("value", AppColumnType.NUMERIC, precision = 6, scale = 2),
                AppOutputColumn("sensor", AppColumnType.UUID),
                AppOutputColumn("flags", AppColumnType.BOOLEAN, arrayDimensions = 1),
                AppOutputColumn("parts", AppColumnType.JSONB),
            ),
        )

    @AfterEach
    fun close() = db.close()

    @Test
    fun `preflight creates nothing and the registered UUID matches the live PostgreSQL 17 table`() {
        store { validateNew(table) }
        db.inTransaction {
            val jdbc = fixtureJdbc()
            assertThat(jdbc.queryForObject("SHOW server_version_num", Int::class.java)).isBetween(170000, 179999)
            assertThat(jdbc.queryForObject("SELECT to_regclass('adapter_output.readings')::text", String::class.java)).isNull()
            assertThat(jdbc.queryForObject("SELECT count(*) FROM homelab_output_tables", Int::class.java)).isZero()
        }
        val output = create()
        val registered = store { registered(output.copy(appTableToken = null)) }
        assertThat(registered.definition).isEqualTo(table)
        assertThat(registered.token).isEqualTo(output.appTableToken)
        val catalog = store { catalog() }
        assertThat(catalog.available).isTrue()
        assertThat(catalog.tables).containsExactly(table)
        db.inTransaction {
            val jdbc = fixtureJdbc()
            assertThat(catalog.database).isEqualTo(jdbc.queryForObject("SELECT current_database()", String::class.java))
            val token =
                jdbc.queryForObject(
                    "SELECT table_token FROM homelab_output_tables WHERE table_name = 'readings'",
                    String::class.java,
                )
            val comment = jdbc.queryForObject("SELECT obj_description('adapter_output.readings'::regclass, 'pg_class')", String::class.java)
            assertThat(token).isEqualTo(output.appTableToken.toString())
            assertThat(comment).isEqualTo(token)
        }
        assertThat(assertThrows<AdapterRuleViolation> { store { validateNew(table) } }.field).isEqualTo("newTable.name")
        assertThat(assertThrows<AdapterRuleViolation> { store { create(table) } }.field).isEqualTo("newTable.name")
        assertThat(store { registered(output) }).isEqualTo(registered)
    }

    @Test
    fun `a conflicting registration fails creation and a table outside the registry is rejected`() {
        val token = UUID.randomUUID()
        db.execute("INSERT INTO homelab_output_tables VALUES ('readings', '$token', '[]')")
        val conflict = assertThrows<AdapterRuleViolation> { store { create(table) } }
        assertThat(conflict.field).isEqualTo("newTable.name")
        db.inTransaction {
            val jdbc = fixtureJdbc()
            assertThat(jdbc.queryForObject("SELECT table_token FROM homelab_output_tables", String::class.java)).isEqualTo(token.toString())
            assertThat(jdbc.queryForObject("SELECT to_regclass('adapter_output.readings')::text", String::class.java)).isNull()
        }
        db.execute("CREATE TABLE adapter_output.manual (id INTEGER)")
        val manual = OutputSettings(schema = APP_OUTPUT_SCHEMA, table = "manual", columns = emptyList(), source = OutputSource.APP_DB)
        assertThat(assertThrows<AdapterRuleViolation> { store { registered(manual) } }.field).isEqualTo("output.table")
        assertThat(store { catalog() }.tables).isEmpty()
    }

    @Test
    fun `omitting a serial column generates an id but an explicit null fails preflight`() {
        val output = create()
        val serial = output.copy(columns = listOf(ColumnMapping("id", MappingSource.INPUT, "id")))
        val invalid = assertThrows<AdapterRuleViolation> { store { validatePayload(serial, mapOf("id" to null)) } }
        assertThat(invalid.field).isEqualTo("output.columns.0.path")
        val defaults = output.copy(columns = emptyList())
        store { validatePayload(defaults, emptyMap()) }
        store { insert(Delivery(UUID.randomUUID(), defaults, "{}")) }
        db.inTransaction {
            val row = fixtureJdbc().queryForMap("SELECT id, value FROM adapter_output.readings")
            assertThat(row).containsEntry("id", 1L).containsEntry("value", null)
        }
    }

    @Test
    fun `validation leaves no row and delivery writes typed columns with the server default id`() {
        val output = create()
        val sensor = UUID.randomUUID()
        val values = mapOf("value" to "21.235", "sensor" to sensor.toString(), "flags" to listOf(true, false), "parts" to mapOf("n" to 7))
        store { validatePayload(output, values) }
        assertThat(rowCount()).isZero()
        store { insert(Delivery(UUID.randomUUID(), output, mapper.writeValueAsString(values))) }
        db.inTransaction {
            val row =
                fixtureJdbc().queryForMap(
                    "SELECT id, value, sensor, flags[1] AS first, flags[2] AS second, parts->>'n' AS n FROM adapter_output.readings",
                )
            assertThat(row).containsEntry("id", 1L).containsEntry("value", "21.24".toBigDecimal())
            assertThat(
                row,
            ).containsEntry("sensor", sensor).containsEntry("first", true).containsEntry("second", false).containsEntry("n", "7")
        }
    }

    @Test
    fun `validation rejects a bad type and delivery reports the SQL state without persisting the row`() {
        val output = create()
        val invalid = mapOf("value" to "not-numeric")
        val badType = assertThrows<AdapterRuleViolation> { store { validatePayload(output, invalid) } }
        assertThat(badType.field).isEqualTo("output.columns")
        val delivery = Delivery(UUID.randomUUID(), output, mapper.writeValueAsString(invalid))
        val failure = assertThrows<AppOutputWriteFailure> { store { insert(delivery) } }
        assertThat(failure.sqlState).isEqualTo("22P02")
        assertThat(rowCount()).isZero()
    }

    @Test
    fun `a constraint added after validation prevents insertion`() {
        val output = create()
        store { validatePayload(output, mapOf("value" to -1)) }
        db.execute("ALTER TABLE adapter_output.readings ADD CHECK (value >= 0)")
        val failure =
            assertThrows<AppOutputWriteFailure> {
                store { insert(Delivery(UUID.randomUUID(), output, """{"value":-1}""")) }
            }
        assertThat(failure.sqlState).isEqualTo("23514")
        assertThat(rowCount()).isZero()
    }

    @Test
    fun `missing or mismatched identity and removed live columns are rejected`() {
        val output = create()
        for (token in listOf(null, UUID.randomUUID())) {
            val stale = output.copy(appTableToken = token)
            val invalid = assertThrows<AdapterRuleViolation> { store { validatePayload(stale, emptyMap()) } }
            assertThat(invalid.field).isEqualTo("output.table")
            assertThrows<AppOutputWriteFailure> { store { insert(Delivery(UUID.randomUUID(), stale, "{}")) } }
        }
        db.execute("ALTER TABLE adapter_output.readings DROP COLUMN value")
        assertThat(assertThrows<AdapterRuleViolation> { store { registered(output) } }.field).isEqualTo("output.columns.0.column")
        assertThat(rowCount()).isZero()
    }

    @Test
    fun `a replacement with the same name and columns is hidden and cannot receive a queued delivery`() {
        val output = create()
        db.execute("ALTER TABLE adapter_output.readings RENAME TO original")
        db.execute("CREATE TABLE adapter_output.readings (LIKE adapter_output.original INCLUDING DEFAULTS)")
        assertThat(store { catalog() }.tables).isEmpty()
        assertThat(assertThrows<AdapterRuleViolation> { store { registered(output) } }.field).isEqualTo("output.table")
        assertThrows<AppOutputWriteFailure> { store { insert(Delivery(UUID.randomUUID(), output, "{}")) } }
        assertThat(rowCount()).isZero()
        db.execute("COMMENT ON TABLE adapter_output.readings IS '${output.appTableToken}'")
        assertThat(store { registered(output) }.token).isEqualTo(output.appTableToken)
    }

    private fun create(): OutputSettings =
        OutputSettings(
            source = OutputSource.APP_DB,
            schema = APP_OUTPUT_SCHEMA,
            table = table.name,
            columns = table.columns.drop(1).map { ColumnMapping(it.name, MappingSource.INPUT, it.name) },
            appTableToken = store { create(table) },
        )

    private fun rowCount() =
        db.inTransaction { fixtureJdbc().queryForObject("SELECT count(*) FROM adapter_output.readings", Int::class.java) }

    private fun <T> store(block: JdbcAppOutputStore.() -> T): T = db.inTransaction { JdbcAppOutputStore(fixtureJdbc(), mapper).block() }
}
