package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.JsonProcessing
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/admin/adapters/data")
class HomelabAdapterController(
    private val adapters: AdapterUseCase,
    private val json: AdapterJson,
) {
    @GetMapping
    fun list(): List<HomelabAdapter> = adapters.list()

    @GetMapping("/{id}")
    fun get(
        @PathVariable id: UUID,
    ): HomelabAdapter = adapters.get(id)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(
        @RequestBody settings: AdapterSettings,
    ): HomelabAdapter = adapters.create(settings)

    @PostMapping("/{id}/settings")
    fun update(
        @PathVariable id: UUID,
        @RequestBody edit: SettingsEdit,
    ): HomelabAdapter = adapters.save(id, edit.version, edit.settings)

    @PostMapping("/{id}/state")
    fun changeState(
        @PathVariable id: UUID,
        @RequestBody change: StateChange,
    ): HomelabAdapter = adapters.changeState(id, change.active)

    @PostMapping("/{id}/restore")
    fun restore(
        @PathVariable id: UUID,
        @RequestBody restore: RestoreVersion,
    ): HomelabAdapter = adapters.restore(id, restore.version, restore.source)

    @PostMapping("/preview")
    fun preview(
        @RequestBody preview: AdapterPreview,
    ): PreviewResult {
        val settings = preview.settings
        val input = json.read(preview.sample)
        val output = JsonProcessing.transform(input, settings.input, settings.sequences)
        if (!preview.includeOutput) return PreviewResult(json.format(output))
        settings.output.checkColumns()
        return PreviewResult(json.format(JsonProcessing.map(input, output, settings.output.columns)))
    }
}

data class SettingsEdit(
    val version: Int,
    val settings: AdapterSettings,
)

data class StateChange(
    val active: Boolean,
)

data class RestoreVersion(
    val version: Int,
    val source: Int,
)

data class AdapterPreview(
    val settings: AdapterSettings,
    val sample: String,
    val includeOutput: Boolean,
)

data class PreviewResult(
    val json: String,
)
