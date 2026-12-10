package com.example.template.homelab.domain.adapter

import java.util.Locale
import java.util.UUID

data class OutputSettings
    // quality-exception: Persist the app table token without changing the external settings and queue shape.
    @Suppress("LongParameterList")
    constructor(
        val connection: PostgresConnection? = null,
        val schema: String,
        val table: String,
        val columns: List<ColumnMapping>,
        val credentialRef: PostgresCredentialRef? = null,
        val source: OutputSource = OutputSource.EXTERNAL,
        val appTableToken: UUID? = null,
    ) {
        fun check() {
            if (source == OutputSource.APP_DB) {
                ensure(schema == APP_OUTPUT_SCHEMA, "output.schema", "앱 DB 출력용 스키마를 선택하세요.")
                ensure(connection == null && credentialRef == null, "output.connection", "앱 DB에는 외부 접속 정보가 필요하지 않습니다.")
            } else {
                ensure(appTableToken == null, "output.table", "외부 연결에는 앱 DB 테이블 참조를 사용할 수 없습니다.")
                checkExternalConnection()
            }
            checkTarget()
        }

        fun externalConnection(): PostgresConnection =
            connection ?: throw AdapterRuleViolation("output.connection", "외부 PostgreSQL 연결을 설정하세요.")

        private fun checkExternalConnection() {
            val destination = externalConnection()
            destination.check()
            ensure(
                (credentialRef == null) != (destination.passwordEnv == null),
                "output.connection.password",
                "DB 연결에 사용할 비밀번호를 등록하세요.",
            )
        }

        fun checkTarget() {
            checkIdentifier(schema, "output.schema")
            checkIdentifier(table, "output.table")
            checkColumns()
        }

        fun checkColumns() {
            ensure(source == OutputSource.APP_DB || columns.isNotEmpty(), "output.columns", "컬럼 매핑을 하나 이상 추가하세요.")
            ensure(columns.map { it.column }.distinct().size == columns.size, "output.columns", "중복 컬럼 매핑을 삭제하세요.")
            columns.forEachIndexed { index, mapping ->
                checkIdentifier(mapping.column, "output.columns.$index.column")
                checkPath(mapping.path, "output.columns.$index.path")
            }
        }
    }

enum class OutputSource { EXTERNAL, APP_DB }

const val APP_OUTPUT_SCHEMA = "adapter_output"

data class PostgresConnection(
    val host: String,
    val port: Int,
    val database: String,
    val user: String,
    val passwordEnv: String? = null,
    val tls: Boolean? = null,
) {
    fun check() {
        ensure(hostPattern.matches(host), "output.connection.host", "호스트 이름 또는 IPv4 주소를 입력하세요.")
        ensure(port in 1..65535, "output.connection.port", "포트 번호는 1~65535입니다.")
        ensure(databasePattern.matches(database), "output.connection.database", "영문, 숫자, 밑줄, 하이픈으로 DB 이름을 입력하세요.")
        checkIdentifier(user, "output.connection.user")
        ensure(
            passwordEnv == null || secretPattern.matches(passwordEnv),
            "output.connection.password",
            "기존 비밀 환경 변수 이름을 확인하세요.",
        )
    }

    fun withCanonicalHost(): PostgresConnection = copy(host = host.lowercase(Locale.ROOT))

    // The existing true/false tokens are part of persisted credential bindings.
    fun accountKey(): String =
        listOf(host.lowercase(Locale.ROOT), port.toString(), database, user, tls?.toString() ?: "prefer")
            .joinToString("") { "${it.length}:$it" }

    companion object {
        private val hostPattern = Regex("[a-zA-Z0-9][a-zA-Z0-9.-]{0,252}")
        private val databasePattern = Regex("[a-zA-Z0-9_-]{1,63}")
        private val secretPattern = Regex("HOMELAB_PG_[A-Z0-9_]+")
    }
}

data class PostgresCredentialRef(
    val id: UUID,
    val adapterId: UUID,
)

data class ColumnMapping(
    val column: String,
    val source: MappingSource,
    val path: String,
)

enum class MappingSource { INPUT, TRANSFORMED }

internal fun checkIdentifier(
    value: String,
    field: String,
) = ensure(
    value.isNotBlank() && value.encodeToByteArray().size <= 63 && value.none(Char::isISOControl),
    field,
    "1~63바이트의 PostgreSQL 식별자를 입력하세요.",
)
