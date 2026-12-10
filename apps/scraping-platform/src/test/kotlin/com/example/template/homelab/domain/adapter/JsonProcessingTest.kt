package com.example.template.homelab.domain.adapter

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JsonProcessingTest {
    private val source = mapOf("device" to mapOf("code" to "lab-1"), "reading" to "21.5")

    @Test
    fun `each row starts with the original and only its final output is merged`() {
        val result =
            JsonProcessing.transform(
                source,
                listOf(InputField("device.code", JsonType.STRING, true)),
                listOf(
                    listOf(
                        Processor(ProcessorKind.EXTRACT, "device.code"),
                        Processor(ProcessorKind.COPY, "code", "original"),
                        Processor(ProcessorKind.RENAME, "code", "id"),
                    ),
                    listOf(
                        Processor(ProcessorKind.REMOVE, "device"),
                        Processor(ProcessorKind.CONVERT, "reading", "NUMBER"),
                    ),
                ),
            )

        assertThat(result).containsExactlyInAnyOrderEntriesOf(
            mapOf("id" to "lab-1", "original" to "lab-1", "reading" to "21.5".toBigDecimal()),
        )
        assertThat(source["reading"]).isEqualTo("21.5")
        assertThat(
            JsonProcessing.map(
                source,
                result,
                listOf(
                    ColumnMapping("raw", MappingSource.INPUT, "reading"),
                    ColumnMapping("value", MappingSource.TRANSFORMED, "reading"),
                ),
            ),
        ).containsExactlyInAnyOrderEntriesOf(mapOf("raw" to "21.5", "value" to "21.5".toBigDecimal()))
    }

    @Test
    fun `missing preceding output and duplicate merge keys identify the responsible block`() {
        val extract = Processor(ProcessorKind.EXTRACT, "reading")
        val missing =
            assertThrows<AdapterRuleViolation> {
                JsonProcessing.transform(source, emptyList(), listOf(listOf(extract, Processor(ProcessorKind.REMOVE, "device"))))
            }
        assertThat(missing.field).isEqualTo("sequences.0.1.path")
        val collision =
            assertThrows<AdapterRuleViolation> {
                JsonProcessing.transform(source, emptyList(), listOf(listOf(extract), listOf(extract)))
            }
        assertThat(collision.field).isEqualTo("sequences.1.0.path")
        val limit =
            assertThrows<AdapterRuleViolation> {
                JsonProcessing.transform(source, emptyList(), listOf(List(4) { extract }))
            }
        assertThat(limit.field).isEqualTo("sequences.0")
    }
}
