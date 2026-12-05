package com.example.template.homelab.domain.adapter

import com.example.template.homelab.adapterSettings
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AppOutputTableTest {
    @Test
    fun `duplicate columns and invalid parameters identify the editable field`() {
        val column = AppOutputColumn("reading", AppColumnType.NUMERIC, precision = 8, scale = -1)
        val duplicate = assertThrows<AdapterRuleViolation> { AppOutputTable("fixture", listOf(column, column)).check() }
        assertThat(duplicate.field).isEqualTo("newTable.columns.1.name")

        val invalidScale = assertThrows<AdapterRuleViolation> { column.copy(precision = null).check("newTable.columns.0") }
        assertThat(invalidScale.field).isEqualTo("newTable.columns.0.scale")

        val serialArray =
            assertThrows<AdapterRuleViolation> {
                AppOutputColumn("id", AppColumnType.BIGSERIAL, arrayDimensions = 1).check("newTable.columns.0")
            }
        assertThat(serialArray.field).isEqualTo("newTable.columns.0.arrayDimensions")
    }

    @Test
    fun `serial uses its default while the mapping must belong to the selected table`() {
        val table = AppOutputTable("fixture", listOf(AppOutputColumn("id", AppColumnType.SERIAL)))
        val external = adapterSettings().output
        val local = external.copy(connection = null, schema = APP_OUTPUT_SCHEMA, table = table.name, source = OutputSource.APP_DB)

        val failure = assertThrows<AdapterRuleViolation> { table.checkMappings(local) }
        assertThat(failure.field).isEqualTo("output.columns.0.column")
        table.checkMappings(local.copy(columns = emptyList()))
    }

    @Test
    fun `serial permits a supplied number or omitted mapping but rejects an explicitly mapped null`() {
        val table = AppOutputTable("fixture", listOf(AppOutputColumn("id", AppColumnType.BIGSERIAL)))
        val mapping = ColumnMapping("id", MappingSource.INPUT, "raw")
        val output = adapterSettings().output.copy(columns = listOf(mapping))

        table.checkValues(output.copy(columns = emptyList()), emptyMap())
        table.checkValues(output, mapOf("id" to 7))
        val failure = assertThrows<AdapterRuleViolation> { table.checkValues(output, mapOf("id" to null)) }
        assertThat(failure.field).isEqualTo("output.columns.0.path")
    }

    @Test
    fun `app output cannot select a private application schema or borrow an external connection`() {
        val fixture = adapterSettings().output.copy(source = OutputSource.APP_DB)
        val schema = assertThrows<AdapterRuleViolation> { fixture.check() }
        assertThat(schema.field).isEqualTo("output.schema")
        val external = assertThrows<AdapterRuleViolation> { fixture.copy(schema = APP_OUTPUT_SCHEMA).check() }
        assertThat(external.field).isEqualTo("output.connection")
    }
}
