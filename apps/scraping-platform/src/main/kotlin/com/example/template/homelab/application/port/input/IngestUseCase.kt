package com.example.template.homelab.application.port.input

import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.JsonObject

interface IngestUseCase {
    fun start(slug: String): ActiveIngestAdapter?

    fun prepare(
        settings: AdapterSettings,
        input: JsonObject,
    ): JsonObject

    fun accept(
        request: ReceivedRequest,
        values: JsonObject,
    )
}

interface DeliveryUseCase {
    fun deliverDue()
}
