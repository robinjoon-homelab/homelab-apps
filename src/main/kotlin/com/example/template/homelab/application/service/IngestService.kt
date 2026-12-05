package com.example.template.homelab.application.service

import com.example.template.homelab.application.model.ActiveIngestAdapter
import com.example.template.homelab.application.model.ReceivedRequest
import com.example.template.homelab.application.model.RequestProcessingFailure
import com.example.template.homelab.application.model.RequestStage
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.AppOutputWriteFailure
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.JsonObject
import com.example.template.homelab.domain.adapter.JsonProcessing
import com.example.template.homelab.domain.adapter.OutputSettings
import com.example.template.homelab.domain.adapter.OutputSource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Transactional(readOnly = true)
class IngestService(
    private val adapters: AdapterRepository,
    private val deliveries: DeliveryStore,
    private val clock: Clock,
    private val appOutput: AppOutputStore,
) : IngestUseCase {
    override fun start(slug: String): ActiveIngestAdapter? =
        adapters.findActive(slug)?.let { ActiveIngestAdapter(it.id, it.current.number, it.current.settings) }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    override fun prepare(
        settings: AdapterSettings,
        input: JsonObject,
    ): JsonObject {
        val transformed = JsonProcessing.transform(input, settings.input, settings.sequences)
        return JsonProcessing.map(input, transformed, settings.output.columns)
    }

    @Transactional
    override fun accept(
        request: ReceivedRequest,
        values: JsonObject,
    ) {
        val output = request.adapter.settings.output
        if (output.source == OutputSource.APP_DB) validateAppOutput(output, values)
        deliveries.add(request.id, output, values, clock.instant())
    }

    private fun validateAppOutput(
        output: OutputSettings,
        values: JsonObject,
    ) {
        try {
            appOutput.validatePayload(output, values)
        } catch (failure: AppOutputWriteFailure) {
            throw RequestProcessingFailure(RequestStage.MAPPING, failure)
        }
    }
}
