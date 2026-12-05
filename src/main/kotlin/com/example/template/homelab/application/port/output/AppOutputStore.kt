package com.example.template.homelab.application.port.output

import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.application.model.Delivery
import com.example.template.homelab.application.model.RegisteredAppOutputTable
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.OutputSettings
import java.util.UUID

interface AppOutputStore {
    fun catalog(): AppOutputCatalog

    fun validateNew(table: AppOutputTable)

    fun registered(output: OutputSettings): RegisteredAppOutputTable

    fun create(table: AppOutputTable): UUID

    fun validatePayload(
        output: OutputSettings,
        values: JsonObject,
    )

    fun insert(delivery: Delivery)
}

class AppOutputWriteFailure(
    val sqlState: String? = null,
    cause: RuntimeException? = null,
) : RuntimeException("앱 DB로 전달을 완료하지 못했습니다.", cause)
