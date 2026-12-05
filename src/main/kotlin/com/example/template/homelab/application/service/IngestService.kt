package com.example.template.homelab.application.service

import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.JsonProcessing
import com.example.template.homelab.domain.adapter.OutputSource
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Transactional(readOnly = true)
class IngestService(
    private val adapters: AdapterRepository,
    private val deliveries: DeliveryStore,
    private val clock: Clock,
    private val appOutput: AppOutputStore,
) : IngestUseCase {
    override fun start(slug: String): AdapterSettings? = adapters.findActive(slug)?.current?.settings

    @Transactional
    override fun accept(
        settings: AdapterSettings,
        input: JsonObject,
    ): UUID {
        val transformed = JsonProcessing.transform(input, settings.input, settings.sequences)
        val values = JsonProcessing.map(input, transformed, settings.output.columns)
        if (settings.output.source == OutputSource.APP_DB) appOutput.validatePayload(settings.output, values)
        val id = UUID.randomUUID()
        deliveries.add(id, settings.output, values, clock.instant())
        return id
    }
}
