package com.example.template.homelab.domain.adapter

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JsonProcessingTest {
    private val source = mapOf("device" to mapOf("code" to "lab-1"), "reading" to "21.5")

    @Test
    fun `extract accepts a result key and defaults to the last path segment`() {
        val extract = Processor(ProcessorKind.EXTRACT, "device.code", "deviceId")
        assertThat(JsonProcessing.transform(source, emptyList(), listOf(listOf(extract)))).isEqualTo(mapOf("deviceId" to "lab-1"))
        val original = extract.copy(argument = "")
        assertThat(JsonProcessing.transform(source, emptyList(), listOf(listOf(original)))).isEqualTo(mapOf("code" to "lab-1"))
    }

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

    @Test
    fun `the two planning samples map the original id and final value regardless of the second row`() {
        val input = mapOf("device_id" to "d", "reading" to 42)
        val first = listOf(Processor(ProcessorKind.RENAME, "reading", "value"), Processor(ProcessorKind.REMOVE, "device_id"))
        val mapping =
            listOf(
                ColumnMapping("device_id", MappingSource.INPUT, "device_id"),
                ColumnMapping("value", MappingSource.TRANSFORMED, "value"),
            )
        for (removed in listOf("reading", "device_id")) {
            val second = listOf(Processor(ProcessorKind.REMOVE, removed))
            val merged = JsonProcessing.transform(input, emptyList(), listOf(first, second))
            assertThat(merged).isEqualTo(input - removed + ("value" to 42))
            assertThat(JsonProcessing.map(input, merged, mapping)).isEqualTo(mapOf("device_id" to "d", "value" to 42))
        }
    }
}
