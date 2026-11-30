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
