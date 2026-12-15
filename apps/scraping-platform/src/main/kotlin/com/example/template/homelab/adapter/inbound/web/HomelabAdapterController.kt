package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.model.AppOutputCatalog
import com.example.template.homelab.application.port.input.AdapterSettingsDraft
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.AdapterSettings
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.HomelabAdapter
import com.example.template.homelab.domain.adapter.JsonProcessing
import com.example.template.homelab.domain.adapter.OutputSource
import com.example.template.homelab.domain.adapter.PostgresConnection
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.annotation.JsonDeserialize
import tools.jackson.databind.node.NullNode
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
        @RequestBody request: CreateAdapterBody,
    ): HomelabAdapter {
        val body = request.json
        if (!body.has("settings")) {
            throw AdapterRuleViolation("output.connection.password", "새 연결은 설정과 비밀번호를 함께 제출하세요.")
        }
        val submission = json.convert(body, SettingsSubmission::class.java)
        return adapters.create(submission.settings, submission.password, submission.newTable)
    }

    @PostMapping("/{id}/settings")
    fun update(
        @PathVariable id: UUID,
        @RequestBody edit: SettingsEdit,
    ): HomelabAdapter = adapters.save(id, edit.version, AdapterSettingsDraft(edit.settings, edit.password, edit.newTable))

    @GetMapping("/app-tables")
    fun appTables(): AppOutputCatalog = adapters.appTables()

    @PostMapping("/app-tables/validate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun validateAppTable(
        @RequestBody table: AppOutputTable,
    ) = adapters.validateNewTable(table)

    @PostMapping("/connection-check")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun checkConnection(
        @RequestBody check: ConnectionCheck,
    ) {
        adapters.checkConnection(check.id, check.connection, check.password)
    }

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

    @PostMapping("/preview/steps")
    fun previewSteps(
        @RequestBody preview: AdapterPreview,
    ): List<List<StepPreview>> {
        val settings = preview.settings
        val input = json.read(preview.sample)
        return settings.sequences.map { sequence ->
            val steps = mutableListOf<StepPreview>()
            for (count in 1..minOf(sequence.size, 3)) {
                try {
                    val output = JsonProcessing.transform(input, settings.input, listOf(sequence.take(count)))
                    steps.add(StepPreview(json.format(output), null))
                } catch (failure: AdapterRuleViolation) {
                    steps.add(StepPreview(null, failure.message))
                    break
                }
            }
            steps
        }
    }

    @PostMapping("/preview")
    fun preview(
        @RequestBody preview: AdapterPreview,
    ): PreviewResult {
        val settings = preview.settings
        val input = json.read(preview.sample)
        val output = JsonProcessing.transform(input, settings.input, settings.sequences)
        if (!preview.includeOutput) return PreviewResult(json.format(output))
        settings.output.checkColumns()
        if (settings.output.source == OutputSource.APP_DB) adapters.validateAppOutput(settings.output, preview.newTable)
        return PreviewResult(json.format(JsonProcessing.map(input, output, settings.output.columns)))
    }
}

@JsonDeserialize(using = CreateAdapterBodyReader::class)
class CreateAdapterBody(
    val json: JsonNode,
) {
    // Spring MVC renders this argument in its request log before calling the controller.
    override fun toString(): String = "CreateAdapterBody(password=***)"
}

internal class CreateAdapterBodyReader : ValueDeserializer<CreateAdapterBody>() {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): CreateAdapterBody = CreateAdapterBody(context.readTree(parser))

    override fun getNullValue(context: DeserializationContext): CreateAdapterBody = CreateAdapterBody(NullNode.getInstance())
}

class SettingsSubmission(
    val settings: AdapterSettings,
    val password: String? = null,
    val newTable: AppOutputTable? = null,
)

class SettingsEdit(
    val version: Int,
    val settings: AdapterSettings,
    val password: String? = null,
    val newTable: AppOutputTable? = null,
)

class ConnectionCheck(
    val id: UUID? = null,
    val connection: PostgresConnection,
    val password: String? = null,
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
    val newTable: AppOutputTable? = null,
)

data class PreviewResult(
    val json: String,
)

data class StepPreview(
    val json: String?,
    val error: String?,
)
