package com.example.template.homelab.domain.adapter

data class AppOutputTable(
    val name: String,
    val columns: List<AppOutputColumn>,
) {
    fun check() {
        checkIdentifier(name, "newTable.name")
        ensure(columns.size in 1..1600, "newTable.columns", "컬럼을 1~1600개 정의하세요.")
        val names = HashSet<String>()
        columns.forEachIndexed { index, column ->
            val field = "newTable.columns.$index"
            column.check(field)
            ensure(names.add(column.name), "$field.name", "컬럼 이름이 중복됩니다.")
        }
    }

    fun checkMappings(output: OutputSettings) {
        ensure(output.columns.isNotEmpty() || columns.any { it.type.autoIncrement }, "output.columns", "컬럼 매핑을 하나 이상 추가하세요.")
        val names = columns.map { it.name }.toSet()
        output.columns.forEachIndexed { index, mapping ->
            ensure(mapping.column in names, "output.columns.$index.column", "이 테이블에서 기록할 컬럼을 선택하세요.")
        }
    }

    fun checkValues(
        output: OutputSettings,
        values: JsonObject,
    ) {
        val serialColumns = columns.filter { it.type.autoIncrement }.map { it.name }.toSet()
        output.columns.forEachIndexed { index, mapping ->
            ensure(
                mapping.column !in serialColumns || values[mapping.column] != null,
                "output.columns.$index.path",
                "자동 증가 컬럼에 null을 기록할 수 없습니다. 기본값을 쓰려면 매핑을 삭제하세요.",
            )
        }
    }
}

data class AppOutputColumn(
    val name: String,
    val type: AppColumnType,
    val length: Int? = null,
    val precision: Int? = null,
    val scale: Int? = null,
    val arrayDimensions: Int = 0,
) {
    fun check(field: String) {
        checkIdentifier(name, "$field.name")
        ensure(name !in systemColumnNames, "$field.name", "PostgreSQL의 시스템 컬럼 이름을 사용할 수 없습니다.")
        val maxDimensions = if (type.allowsArray) 6 else 0
        ensure(arrayDimensions in 0..maxDimensions, "$field.arrayDimensions", "이 타입의 배열 차원은 0~$maxDimensions 범위입니다.")
        checkLength(field)
        checkPrecision(field)
        checkScale(field)
    }

    private fun checkLength(field: String) {
        if (length == null) return
        ensure(type.parameter == TypeParameter.LENGTH, "$field.length", "이 타입에는 길이를 지정할 수 없습니다.")
        ensure(length in 1..10_485_760, "$field.length", "길이는 1~10485760 범위로 입력하세요.")
    }

    private fun checkPrecision(field: String) {
        if (precision == null) return
        val range =
            when (type.parameter) {
                TypeParameter.NUMERIC -> 1..1000
                TypeParameter.TEMPORAL -> 0..6
                else -> throw AdapterRuleViolation("$field.precision", "이 타입에는 정밀도를 지정할 수 없습니다.")
            }
        ensure(precision in range, "$field.precision", "정밀도는 ${range.first}~${range.last} 범위로 입력하세요.")
    }

    private fun checkScale(field: String) {
        if (scale == null) return
        ensure(type == AppColumnType.NUMERIC && precision != null, "$field.scale", "정밀도를 지정한 numeric에만 소수 자릿수를 입력하세요.")
        ensure(scale in -1000..1000, "$field.scale", "소수 자릿수는 -1000~1000 범위로 입력하세요.")
    }

    private companion object {
        val systemColumnNames = setOf("tableoid", "xmin", "cmin", "xmax", "cmax", "ctid")
    }
}

enum class TypeParameter { NONE, LENGTH, NUMERIC, TEMPORAL }

enum class AppColumnType(
    val label: String,
    val parameter: TypeParameter = TypeParameter.NONE,
    val autoIncrement: Boolean = false,
) {
    SMALLINT("smallint"),
    INTEGER("integer"),
    BIGINT("bigint"),
    SMALLSERIAL("smallserial", autoIncrement = true),
    SERIAL("serial", autoIncrement = true),
    BIGSERIAL("bigserial", autoIncrement = true),
    NUMERIC("numeric", TypeParameter.NUMERIC),
    REAL("real"),
    DOUBLE_PRECISION("double precision"),
    CHAR("character", TypeParameter.LENGTH),
    VARCHAR("character varying", TypeParameter.LENGTH),
    TEXT("text"),
    BOOLEAN("boolean"),
    DATE("date"),
    TIME("time", TypeParameter.TEMPORAL),
    TIMETZ("time with time zone", TypeParameter.TEMPORAL),
    TIMESTAMP("timestamp", TypeParameter.TEMPORAL),
    TIMESTAMPTZ("timestamp with time zone", TypeParameter.TEMPORAL),
    INTERVAL("interval", TypeParameter.TEMPORAL),
    UUID("uuid"),
    JSON("json"),
    JSONB("jsonb"),
    BYTEA("bytea"),
    BIT("bit", TypeParameter.LENGTH),
    VARBIT("bit varying", TypeParameter.LENGTH),
    INET("inet"),
    CIDR("cidr"),
    MACADDR("macaddr"),
    MACADDR8("macaddr8"),
    MONEY("money"),
    XML("xml"),
    POINT("point"),
    BOX("box"),
    INT4RANGE("int4range"),
    INT8RANGE("int8range"),
    NUMRANGE("numrange"),
    DATERANGE("daterange"),
    TSRANGE("tsrange"),
    TSTZRANGE("tstzrange"),
    ;

    val allowsArray: Boolean get() = !autoIncrement
}
