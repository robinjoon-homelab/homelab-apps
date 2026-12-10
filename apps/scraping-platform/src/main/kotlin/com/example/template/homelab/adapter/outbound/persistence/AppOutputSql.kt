package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.domain.adapter.APP_OUTPUT_SCHEMA
import com.example.template.homelab.domain.adapter.AppColumnType
import com.example.template.homelab.domain.adapter.AppOutputColumn
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.TypeParameter
import java.util.UUID

internal object AppOutputSql {
    fun create(table: AppOutputTable): String =
        "CREATE TABLE ${qualified(table.name)} (${table.columns.joinToString(", ", transform = ::columnDefinition)})"

    // COMMENT requires a literal. The token is a server-generated UUID, never user input.
    fun identify(
        table: String,
        token: UUID,
    ): String = "COMMENT ON TABLE ${qualified(table)} IS '$token'"

    fun lock(table: String): String = "LOCK TABLE ${qualified(table)} IN ACCESS SHARE MODE"

    fun insert(output: OutputSettings): String {
        val target = qualified(output.table)
        if (output.columns.isEmpty()) return "INSERT INTO $target DEFAULT VALUES"
        val names = output.columns.joinToString(", ") { identifier(it.column) }
        val values = mappedValues(output)
        return "INSERT INTO $target ($names) SELECT $values FROM ${convertedRow(output.table)}"
    }

    // Keep the converted record on the server, where a fixed-width column may be large.
    fun validateValues(output: OutputSettings): String = "SELECT ROW(${mappedValues(output)}) IS NULL FROM ${convertedRow(output.table)}"

    private fun mappedValues(output: OutputSettings): String = output.columns.joinToString(", ") { "mapped.${identifier(it.column)}" }

    private fun convertedRow(table: String): String =
        "pg_catalog.json_populate_record(NULL::${qualified(table)}, CAST(? AS json)) AS mapped"

    private fun columnDefinition(column: AppOutputColumn): String {
        val type = column.type
        if (type.autoIncrement) return "${identifier(column.name)} ${type.label}"
        val array = "[]".repeat(column.arrayDimensions)
        // INTERVAL(p) uses the SQL grammar for fractional-second precision.
        val sqlType = if (type == AppColumnType.INTERVAL) "INTERVAL" else "pg_catalog.${pgType(type)}"
        return "${identifier(column.name)} $sqlType${modifier(column)}$array"
    }

    private fun modifier(column: AppOutputColumn): String =
        when (column.type.parameter) {
            TypeParameter.NONE -> ""
            TypeParameter.LENGTH -> length(column)
            TypeParameter.NUMERIC -> column.precision?.let { "($it,${column.scale ?: 0})" }.orEmpty()
            TypeParameter.TEMPORAL -> column.precision?.let { "($it)" }.orEmpty()
        }

    private fun length(column: AppOutputColumn): String {
        val default = if (column.type in setOf(AppColumnType.CHAR, AppColumnType.BIT)) 1 else null
        return (column.length ?: default)?.let { "($it)" }.orEmpty()
    }

    private fun pgType(type: AppColumnType): String =
        when (type) {
            AppColumnType.SMALLINT -> "int2"
            AppColumnType.INTEGER -> "int4"
            AppColumnType.BIGINT -> "int8"
            AppColumnType.REAL -> "float4"
            AppColumnType.DOUBLE_PRECISION -> "float8"
            AppColumnType.CHAR -> "bpchar"
            AppColumnType.VARCHAR -> "varchar"
            AppColumnType.BOOLEAN -> "bool"
            AppColumnType.TIMETZ -> "timetz"
            AppColumnType.TIMESTAMPTZ -> "timestamptz"
            AppColumnType.VARBIT -> "varbit"
            else -> type.label
        }

    private fun qualified(table: String): String = "${identifier(APP_OUTPUT_SCHEMA)}.${identifier(table)}"

    private fun identifier(value: String): String = "\"${value.replace("\"", "\"\"")}\""
}
