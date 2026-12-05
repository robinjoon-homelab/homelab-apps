package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.model.RequestSnapshot
import com.example.template.homelab.application.model.SnapshotKind
import com.example.template.homelab.domain.adapter.ColumnMapping
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.MappingSource
import tools.jackson.core.JacksonException
import tools.jackson.core.JsonGenerator
import tools.jackson.databind.ObjectMapper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.text.Normalizer
import java.util.Locale

internal class RequestSnapshotJson(
    private val mapper: ObjectMapper,
) {
    fun input(body: JsonObject): RequestSnapshot = encode { writeMasked(it, body) }

    fun output(
        body: JsonObject,
        values: JsonObject,
        columns: List<ColumnMapping>,
    ): RequestSnapshot {
        val hideTransformed = columns.any { it.source == MappingSource.TRANSFORMED } && hasSensitiveField(body)
        return encode { generator ->
            generator.writeStartObject()
            columns.forEach { mapping ->
                generator.writeName(mapping.column)
                val value = if (isSensitiveMapping(mapping, hideTransformed)) MASK else values[mapping.column]
                writeMasked(generator, value)
            }
            generator.writeEndObject()
        }
    }

    private fun isSensitiveMapping(
        mapping: ColumnMapping,
        hideTransformed: Boolean,
    ): Boolean =
        sensitive(mapping.column) ||
            sensitive(mapping.path) ||
            (mapping.source == MappingSource.TRANSFORMED && hideTransformed)

    private fun writeMasked(
        generator: JsonGenerator,
        value: Any?,
    ) {
        when (value) {
            is Map<*, *> -> {
                generator.writeStartObject()
                value.forEach { (key, field) ->
                    val name = key.toString()
                    generator.writeName(name)
                    writeMasked(generator, maskedField(name, field))
                }
                generator.writeEndObject()
            }

            is List<*> -> {
                generator.writeStartArray()
                value.forEach { writeMasked(generator, it) }
                generator.writeEndArray()
            }

            else -> {
                generator.writePOJO(value)
            }
        }
        generator.flush()
    }

    private fun maskedField(
        name: String,
        value: Any?,
    ): Any? = if (sensitive(name)) MASK else value

    private fun hasSensitiveField(value: Any?): Boolean =
        when (value) {
            is Map<*, *> -> value.any { (key, field) -> sensitive(key.toString()) || hasSensitiveField(field) }
            is List<*> -> value.any(::hasSensitiveField)
            else -> false
        }

    private fun sensitive(key: String): Boolean {
        val normalized = Normalizer.normalize(key, Normalizer.Form.NFKC).lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
        return secretNames.any(normalized::contains)
    }

    private fun encode(write: (JsonGenerator) -> Unit): RequestSnapshot {
        val output = SnapshotOutput()
        return runCatching {
            mapper.createGenerator(output).use(write)
            RequestSnapshot(SnapshotKind.JSON, json = output.text())
        }.getOrElse { failure ->
            when {
                failure is SnapshotLimit || failure.cause is SnapshotLimit -> {
                    RequestSnapshot(SnapshotKind.TOO_LARGE, reason = "표시 한도인 4 KiB를 넘어서 본문을 생략했습니다.")
                }

                failure is JacksonException -> {
                    RequestSnapshot(SnapshotKind.UNAVAILABLE, reason = "본문을 표시용 JSON으로 변환하지 못했습니다.")
                }

                else -> {
                    throw failure
                }
            }
        }
    }

    private class SnapshotOutput : OutputStream() {
        private val bytes = ByteArrayOutputStream(SNAPSHOT_BYTES)

        override fun write(value: Int) {
            reserve(1)
            bytes.write(value)
        }

        override fun write(
            value: ByteArray,
            offset: Int,
            length: Int,
        ) {
            reserve(length)
            bytes.write(value, offset, length)
        }

        fun text(): String = bytes.toString(UTF_8)

        private fun reserve(length: Int) {
            if (length > SNAPSHOT_BYTES - bytes.size()) throw SnapshotLimit()
        }
    }

    private class SnapshotLimit : IOException("Request history snapshot size limit reached")

    private companion object {
        const val SNAPSHOT_BYTES = 4096
        const val MASK = "***"
        val secretNames =
            listOf(
                "password",
                "passwd",
                "passphrase",
                "pwd",
                "token",
                "secret",
                "authorization",
                "apikey",
                "cookie",
                "credential",
                "privatekey",
                "jwt",
                "비밀번호",
                "토큰",
            )
    }
}
