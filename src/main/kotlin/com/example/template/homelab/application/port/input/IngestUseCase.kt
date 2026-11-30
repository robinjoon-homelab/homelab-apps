package com.example.template.homelab.application.port.input

import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.JsonObject
import java.util.UUID

interface IngestUseCase {
    fun start(slug: String): AdapterSettings?

    fun accept(
        settings: AdapterSettings,
        input: JsonObject,
    ): UUID
}

interface DeliveryUseCase {
    fun deliverDue()
}
