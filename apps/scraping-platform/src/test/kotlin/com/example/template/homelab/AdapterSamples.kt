package com.example.template.homelab

import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.ColumnMapping
import com.example.template.homelab.domain.adapter.InputField
import com.example.template.homelab.domain.adapter.JsonType
import com.example.template.homelab.domain.adapter.MappingSource
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.Processor
import com.example.template.homelab.domain.adapter.ProcessorKind

fun adapterSettings(): AdapterSettings =
    AdapterSettings(
        "샘플 수집",
        "lab",
        listOf(InputField("device.id", JsonType.STRING, true)),
        listOf(listOf(Processor(ProcessorKind.EXTRACT, "device.id"))),
        OutputSettings(
            PostgresConnection("127.0.0.1", 5432, "lab", "sample", "HOMELAB_PG_SAMPLE", false),
            "public",
            "readings",
            listOf(ColumnMapping("device_id", MappingSource.TRANSFORMED, "id")),
        ),
    )

// Preview and ingestion consume the same cases, with expected values independent of the implementation.
internal object ReadingSample {
    val raw = "21.1234567890123456789"
    val input = mapOf("device" to mapOf("id" to raw))
    val transformed = mapOf("id" to raw.toBigDecimal())
    val mapped = mapOf("raw" to raw, "reading" to raw.toBigDecimal())
    private val base = adapterSettings()
    val settings =
        base.copy(
            sequences =
                listOf(
                    listOf(Processor(ProcessorKind.EXTRACT, "device.id"), Processor(ProcessorKind.CONVERT, "id", "NUMBER")),
                ),
            output =
                base.output.copy(
                    columns =
                        listOf(
                            ColumnMapping("raw", MappingSource.INPUT, "device.id"),
                            ColumnMapping("reading", MappingSource.TRANSFORMED, "id"),
                        ),
                ),
        )
    val missingColumn =
        settings.copy(
            output = settings.output.copy(columns = listOf(ColumnMapping("reading", MappingSource.TRANSFORMED, "absent"))),
        )
}
