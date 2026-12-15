package com.example.template.homelab.domain.adapter

typealias JsonObject = Map<String, Any?>

object JsonProcessing {
    fun transform(
        input: JsonObject,
        schema: List<InputField>,
        sequences: List<List<Processor>>,
    ): JsonObject {
        validateInput(input, schema)
        checkSequences(sequences)
        return buildMap {
            sequences.forEachIndexed { index, sequence ->
                val field = "sequences.$index"
                val output =
                    sequence.foldIndexed(input) { step, value, processor ->
                        applyProcessor(value, processor, "$field.$step")
                    }
                val collision = output.keys.firstOrNull { containsKey(it) }
                checkCollision(collision, "$field.${sequence.lastIndex}.path")
                putAll(output)
            }
        }
    }

    private fun checkCollision(
        collision: String?,
        field: String,
    ) {
        if (collision != null) {
            throw AdapterRuleViolation(
                field,
                "병합 키 '$collision'이 앞 시퀀스와 겹칩니다.",
                ingestDetail = "병합 키가 앞 시퀀스와 겹칩니다.",
            )
        }
    }

    fun map(
        input: JsonObject,
        transformed: JsonObject,
        columns: List<ColumnMapping>,
    ): JsonObject =
        columns
            .mapIndexed { index, column ->
                val source = if (column.source == MappingSource.INPUT) input else transformed
                val field = "output.columns.$index.path"
                checkPath(column.path, field)
                val value = source.lookup(column.path)
                ensure(value !== MissingField, field, "JSON에서 '${column.path}' 필드를 찾을 수 없습니다.")
                column.column to value
            }.toMap()

    private fun validateInput(
        input: JsonObject,
        fields: List<InputField>,
    ) {
        fields.forEachIndexed { index, field ->
            val target = "input.$index.path"
            val value = input.lookup(field.path)
            if (value === MissingField) {
                ensure(!field.required, target, "샘플 또는 요청에 필수 필드 '${field.path}'을 추가하세요.")
            } else {
                ensure(field.type.matches(value), target, "'${field.path}'의 값을 ${field.type.name} 자료형으로 바꾸세요.")
            }
        }
    }

    private fun applyProcessor(
        source: JsonObject,
        processor: Processor,
        field: String,
    ): JsonObject {
        val path = processor.path.split('.')
        val key = path.last()
        val value = source.lookup(processor.path)
        ensure(value !== MissingField, "$field.path", "이 처리기의 입력에 '${processor.path}' 필드가 없습니다.")
        if (processor.kind == ProcessorKind.EXTRACT) return mapOf(processor.argument.ifBlank { key } to value)
        return source.editObject(path.dropLast(1)) { parent ->
            when (processor.kind) {
                ProcessorKind.REMOVE -> parent - key
                ProcessorKind.COPY -> parent.withNewKey(processor.argument, value, field)
                ProcessorKind.RENAME -> (parent - key).withNewKey(processor.argument, value, field)
                ProcessorKind.CONVERT -> parent + (key to convert(value, processor.argument, "$field.argument"))
                ProcessorKind.EXTRACT -> error("Extraction is handled before editing")
            }
        }
    }

    private fun convert(
        value: Any?,
        operation: String,
        field: String,
    ): Any =
        when (Conversion.valueOf(operation)) {
            Conversion.NUMBER -> value.toString().toBigDecimalOrNull()
            Conversion.STRING -> (value as? String) ?: (value as? Number)?.toString() ?: (value as? Boolean)?.toString()
            Conversion.BOOLEAN -> value.toString().lowercase().toBooleanStrictOrNull()
            Conversion.TRIM -> (value as? String)?.trim()
            Conversion.UPPERCASE -> (value as? String)?.uppercase()
            Conversion.LOWERCASE -> (value as? String)?.lowercase()
        } ?: throw AdapterRuleViolation(field, "현재 값을 이 연산으로 변형할 수 없습니다.")
}

private object MissingField

private fun JsonObject.lookup(path: String): Any? =
    path.split('.').fold(this as Any?) { value, segment ->
        if (value is Map<*, *> && value.containsKey(segment)) value[segment] else MissingField
    }

private fun JsonObject.editObject(
    path: List<String>,
    edit: (JsonObject) -> JsonObject,
): JsonObject {
    if (path.isEmpty()) return edit(this)
    val key = path.first()
    val child = checkNotNull(getValue(key) as? Map<*, *>)
    val objectChild = child.entries.associate { (name, value) -> checkNotNull(name as? String) to value }
    return this + (key to objectChild.editObject(path.drop(1), edit))
}

private fun JsonObject.withNewKey(
    key: String,
    value: Any?,
    field: String,
): JsonObject {
    ensure(!containsKey(key), "$field.argument", "키 '$key'이 이미 있습니다. 다른 이름을 입력하세요.")
    return this + (key to value)
}
