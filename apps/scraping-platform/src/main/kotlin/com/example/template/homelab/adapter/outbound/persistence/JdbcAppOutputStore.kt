package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.model.RegisteredAppOutputTable
import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import com.example.template.homelab.domain.adapter.APP_OUTPUT_SCHEMA
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AppOutputColumn
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.OutputSource
import com.example.template.homelab.domain.adapter.ensure
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import java.sql.ResultSet
import java.sql.SQLException
import java.util.UUID

class JdbcAppOutputStore(
    private val jdbc: JdbcTemplate,
    private val mapper: ObjectMapper,
) : AppOutputStore {
    override fun catalog(): AppOutputCatalog {
        val database = postgresDatabase() ?: return AppOutputCatalog(false, emptyList())
        val tables = jdbc.query("$REGISTERED_TABLES_SQL ORDER BY registry.table_name", { row, _ -> read(row) }, APP_OUTPUT_SCHEMA)
        return AppOutputCatalog(true, tables, database)
    }

    override fun registered(output: OutputSettings): RegisteredAppOutputTable {
        requirePostgres()
        ensure(output.source == OutputSource.APP_DB && output.schema == APP_OUTPUT_SCHEMA, "output.table", "앱 DB 출력용 테이블을 선택하세요.")
        verifyToken(findRegistered(output.table), output)
        // DROP, rename and type changes must wait until this transaction completes.
        jdbc.execute(AppOutputSql.lock(output.table))
        val target = findRegistered(output.table)
        verifyToken(target, output)
        target.definition.checkMappings(output)
        checkLiveColumns(output)
        return target
    }

    private fun findRegistered(name: String): RegisteredAppOutputTable =
        jdbc
            .query(
                "$REGISTERED_TABLES_SQL AND registry.table_name = ?",
                { row, _ -> RegisteredAppOutputTable(read(row), UUID.fromString(row.getString("table_token"))) },
                APP_OUTPUT_SCHEMA,
                name,
            ).singleOrNull() ?: throw AdapterRuleViolation("output.table", "앱이 생성한 출력 테이블을 선택하세요.")

    private fun verifyToken(
        target: RegisteredAppOutputTable,
        output: OutputSettings,
    ) {
        ensure(
            output.appTableToken == null || target.token == output.appTableToken,
            "output.table",
            "설정에 연결된 앱 DB 테이블이 바뀌었습니다.",
        )
    }

    private fun checkLiveColumns(output: OutputSettings) {
        if (output.columns.isEmpty()) return
        val columns = jdbc.queryForList(LIVE_COLUMNS_SQL, String::class.java, APP_OUTPUT_SCHEMA, output.table).toSet()
        output.columns.forEachIndexed { index, mapping ->
            ensure(mapping.column in columns, "output.columns.$index.column", "이 컬럼이 앱 DB 테이블에서 삭제되었거나 이름이 바뀌었습니다.")
        }
    }

    override fun validateNew(table: AppOutputTable) {
        requirePostgres()
        table.check()
        val exists =
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM homelab_output_tables WHERE table_name = ? " +
                    "UNION ALL SELECT 1 FROM pg_catalog.pg_class AS rel JOIN pg_catalog.pg_namespace AS ns ON ns.oid = rel.relnamespace " +
                    "WHERE ns.nspname = ? AND rel.relname = ?)",
                Boolean::class.javaObjectType,
                table.name,
                APP_OUTPUT_SCHEMA,
                table.name,
            )
        if (exists == true) throw duplicateName()
    }

    override fun create(table: AppOutputTable): UUID =
        try {
            val token = UUID.randomUUID()
            jdbc.execute(AppOutputSql.create(table))
            jdbc.execute(AppOutputSql.identify(table.name, token))
            jdbc
                .update(
                    "INSERT INTO homelab_output_tables(table_name, table_token, columns_json) VALUES (?, ?, ?)",
                    table.name,
                    token.toString(),
                    mapper.writeValueAsString(table.columns),
                ).also { check(it == 1) }
            token
        } catch (failure: DataAccessException) {
            if (sqlState(failure) in duplicateStates) throw duplicateName()
            throw AdapterRuleViolation("newTable.name", "출력 테이블을 만들지 못했습니다. 이름, 타입과 앱 DB 권한을 확인하세요.", failure)
        }

    override fun validatePayload(
        output: OutputSettings,
        values: JsonObject,
    ) {
        try {
            val target = pinnedTarget(output)
            target.definition.checkValues(output, values)
            if (output.columns.isEmpty()) return
            jdbc.queryForObject(AppOutputSql.validateValues(output), Boolean::class.javaObjectType, mapper.writeValueAsString(values))
        } catch (failure: DataAccessException) {
            if (sqlState(failure)?.startsWith("22") == true) {
                throw AdapterRuleViolation("output.columns", "입력 값을 앱 DB 대상 컬럼 타입으로 변환할 수 없습니다.")
            }
            throw AppOutputWriteFailure(sqlState(failure))
        }
    }

    override fun insert(delivery: Delivery) {
        try {
            val output = delivery.settings
            pinnedTarget(output)
            val sql = AppOutputSql.insert(output)
            val count = if (output.columns.isEmpty()) jdbc.update(sql) else jdbc.update(sql, delivery.payload)
            if (count != 1) throw AppOutputWriteFailure()
        } catch (failure: DataAccessException) {
            throw AppOutputWriteFailure(sqlState(failure))
        } catch (failure: AdapterRuleViolation) {
            throw AppOutputWriteFailure(cause = failure)
        }
    }

    private fun pinnedTarget(output: OutputSettings): RegisteredAppOutputTable {
        ensure(output.appTableToken != null, "output.table", "설정에 연결된 앱 DB 테이블 참조가 없습니다.")
        return registered(output)
    }

    private fun postgresDatabase(): String? =
        jdbc.execute(ConnectionCallback { if (it.metaData.databaseProductName == "PostgreSQL") it.catalog else null })

    private fun requirePostgres() {
        if (postgresDatabase() == null) {
            throw AdapterRuleViolation("output.source", "앱 DB 출력에는 PostgreSQL이 필요합니다.")
        }
    }

    private fun read(result: ResultSet): AppOutputTable =
        AppOutputTable(result.getString("table_name"), mapper.readValue(result.getString("columns_json"), columnList))

    private fun duplicateName(): AdapterRuleViolation = AdapterRuleViolation("newTable.name", "앱 DB 출력용 이름공간에 이미 같은 이름이 있습니다.")

    private fun sqlState(failure: DataAccessException): String? = (failure.mostSpecificCause as? SQLException)?.sqlState

    private companion object {
        val columnList = object : TypeReference<List<AppOutputColumn>>() {}
        val duplicateStates = setOf("23505", "42P07", "42710")
        const val REGISTERED_TABLES_SQL =
            "SELECT registry.table_name, registry.columns_json, registry.table_token FROM homelab_output_tables AS registry " +
                "JOIN pg_catalog.pg_class AS rel ON rel.relname = registry.table_name " +
                "JOIN pg_catalog.pg_namespace AS ns ON ns.oid = rel.relnamespace WHERE ns.nspname = ? AND rel.relkind = 'r' " +
                "AND pg_catalog.obj_description(rel.oid, 'pg_class') = registry.table_token"
        const val LIVE_COLUMNS_SQL =
            "SELECT attribute.attname FROM pg_catalog.pg_attribute AS attribute " +
                "JOIN pg_catalog.pg_class AS rel ON rel.oid = attribute.attrelid " +
                "JOIN pg_catalog.pg_namespace AS ns ON ns.oid = rel.relnamespace " +
                "WHERE ns.nspname = ? AND rel.relname = ? AND attribute.attnum > 0 AND NOT attribute.attisdropped"
    }
}
