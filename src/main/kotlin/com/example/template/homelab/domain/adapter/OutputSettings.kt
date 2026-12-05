package com.example.template.homelab.domain.adapter

import java.util.Locale
import java.util.UUID

data class OutputSettings(
    val connection: PostgresConnection,
    val schema: String,
    val table: String,
    val columns: List<ColumnMapping>,
    val credentialRef: PostgresCredentialRef? = null,
) {
    fun check() {
        connection.check()
        ensure(
            (credentialRef == null) != (connection.passwordEnv == null),
            "output.connection.password",
            "DB 연결에 사용할 비밀번호를 등록하세요.",
        )
        checkTarget()
    }

    fun checkTarget() {
        checkIdentifier(schema, "output.schema")
        checkIdentifier(table, "output.table")
        checkColumns()
    }

    fun checkColumns() {
        ensure(columns.isNotEmpty(), "output.columns", "컬럼 매핑을 하나 이상 추가하세요.")
        ensure(columns.map { it.column }.distinct().size == columns.size, "output.columns", "중복 컬럼 매핑을 삭제하세요.")
        columns.forEachIndexed { index, mapping ->
            checkIdentifier(mapping.column, "output.columns.$index.column")
            checkPath(mapping.path, "output.columns.$index.path")
        }
    }
}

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

private fun checkIdentifier(
    value: String,
    field: String,
) = ensure(
    value.isNotBlank() && value.encodeToByteArray().size <= 63 && value.none(Char::isISOControl),
    field,
    "1~63바이트의 PostgreSQL 식별자를 입력하세요.",
)
