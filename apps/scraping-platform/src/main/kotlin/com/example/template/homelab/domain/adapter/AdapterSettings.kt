package com.example.template.homelab.domain.adapter

import java.util.Collections

data class AdapterSettings(
    val name: String,
    val slug: String,
    val input: List<InputField>,
    val sequences: List<List<Processor>>,
    val output: OutputSettings,
) {
    fun checked(): AdapterSettings {
        ensure(name.isNotBlank() && name.length <= 120, "name", "이름을 1~120자로 입력하세요.")
        ensure(slugPattern.matches(slug), "slug", "영문 소문자, 숫자, 하이픈으로 수신 경로 1~64자를 입력하세요.")
        ensure(input.map { it.path }.distinct().size == input.size, "input", "중복 입력 경로를 삭제하세요.")
        input.forEachIndexed { index, field -> checkPath(field.path, "input.$index.path") }
        checkSequences(sequences)
        output.check()
        return copy(
            input = Collections.unmodifiableList(input.toList()),
            sequences = Collections.unmodifiableList(sequences.map { Collections.unmodifiableList(it.toList()) }),
            output =
                output.copy(
                    connection = output.connection?.withCanonicalHost(),
                    columns = Collections.unmodifiableList(output.columns.toList()),
                ),
        )
    }

    companion object {
        private val slugPattern = Regex("[a-z0-9][a-z0-9-]{0,63}")
    }
}

data class InputField(
    val path: String,
    val type: JsonType,
    val required: Boolean,
)

enum class JsonType {
    STRING,
    NUMBER,
    BOOLEAN,
    OBJECT,
    ARRAY,
    NULL,
    ;

    fun matches(value: Any?): Boolean =
        when (this) {
            STRING -> value is String
            NUMBER -> value is Number
            BOOLEAN -> value is Boolean
            OBJECT -> value is Map<*, *>
            ARRAY -> value is List<*>
            NULL -> value == null
        }
}

data class Processor(
    val kind: ProcessorKind,
    val path: String,
    val argument: String = "",
)

enum class ProcessorKind { EXTRACT, REMOVE, COPY, RENAME, CONVERT }

enum class Conversion { NUMBER, STRING, BOOLEAN, TRIM, UPPERCASE, LOWERCASE }

class AdapterRuleViolation(
    val field: String,
    message: String,
    cause: Throwable? = null,
    val ingestDetail: String = message,
) : RuntimeException(message, cause)

internal fun ensure(
    condition: Boolean,
    field: String,
    message: String,
) {
    if (!condition) throw AdapterRuleViolation(field, message)
}

internal fun checkPath(
    path: String,
    field: String,
) = ensure(path.split('.').none(String::isBlank), field, "점으로 구분된 JSON 필드 경로를 입력하세요.")

internal fun checkSequences(sequences: List<List<Processor>>) {
    ensure(sequences.isNotEmpty(), "sequences", "시퀀스를 하나 이상 추가하세요.")
    sequences.forEachIndexed { index, sequence -> checkSequence(sequence, "sequences.$index") }
}

private fun checkSequence(
    sequence: List<Processor>,
    field: String,
) {
    ensure(sequence.size in 1..3, field, "시퀀스에 처리기를 1~3개 추가하세요.")
    sequence.forEachIndexed { index, processor -> checkProcessor(processor, "$field.$index") }
}

private fun checkProcessor(
    processor: Processor,
    field: String,
) {
    checkPath(processor.path, "$field.path")
    when (processor.kind) {
        ProcessorKind.COPY, ProcessorKind.RENAME -> {
            ensure(
                processor.argument.isNotBlank() && '.' !in processor.argument,
                "$field.argument",
                "새 키를 입력하세요. 점은 경로 구분자입니다.",
            )
        }

        ProcessorKind.CONVERT -> {
            ensure(Conversion.entries.any { it.name == processor.argument }, "$field.argument", "값 변형 연산을 선택하세요.")
        }

        ProcessorKind.EXTRACT -> {
            ensure('.' !in processor.argument, "$field.argument", "새 키에는 점을 쓸 수 없습니다.")
        }

        ProcessorKind.REMOVE -> {
            Unit
        }
    }
}
