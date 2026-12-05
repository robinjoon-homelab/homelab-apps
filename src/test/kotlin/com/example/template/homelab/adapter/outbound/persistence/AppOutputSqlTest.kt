package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.domain.adapter.AppColumnType
import com.example.template.homelab.domain.adapter.AppOutputColumn
import com.example.template.homelab.domain.adapter.AppOutputTable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AppOutputSqlTest {
    @Test
    fun `uses quoted names, canonical PostgreSQL types and typed modifiers`() {
        val fixture =
            AppOutputTable(
                "table;fixture",
                listOf(
                    AppOutputColumn("id", AppColumnType.BIGSERIAL),
                    AppOutputColumn("quote\"here", AppColumnType.VARCHAR, length = 32, arrayDimensions = 2),
                    AppOutputColumn("value", AppColumnType.NUMERIC, precision = 10, scale = -2),
                    AppOutputColumn("when", AppColumnType.TIMESTAMPTZ, precision = 3),
                    AppOutputColumn("duration", AppColumnType.INTERVAL, precision = 6, arrayDimensions = 1),
                ),
            )
        assertThat(AppOutputSql.create(fixture)).isEqualTo(
            """CREATE TABLE "adapter_output"."table;fixture" """ +
                """("id" bigserial, "quote""here" pg_catalog.varchar(32)[][], "value" pg_catalog.numeric(10,-2), """ +
                """"when" pg_catalog.timestamptz(3), "duration" INTERVAL(6)[])""",
        )
    }
}
