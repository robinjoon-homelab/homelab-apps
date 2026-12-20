package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import kotlin.uuid.Uuid

@Serializable
data class LibraryTemplate(
    val id: String,
    val name: String,
    val version: Long,
    val builtIn: Boolean,
    val scope: String = if (builtIn) "global" else "space",
    val blocks: List<@Serializable(with = StoredBlock::class) EditorBlock> = emptyList(),
)

@Serializable
data class LibraryState(val id: String, val name: String, val meaning: String)

@Serializable
data class LibraryDefinition(
    val id: String = "",
    val name: String = "",
    val version: Long = 0,
    val builtIn: Boolean = false,
    val startStateId: String = "",
    val states: List<LibraryState> = emptyList(),
    val scope: String = if (builtIn) "global" else "space",
) {
    val start get() = states.find { it.id == startStateId }

    fun duplicate(): LibraryDefinition {
        val fresh = states.map { it.copy(id = Uuid.random().toString()) }
        return LibraryDefinition(name = "$name 사본", states = fresh, startStateId = fresh[states.indexOf(start)].id)
    }

    fun without(stateId: String, destination: String?) = copy(
        startStateId = if (startStateId == stateId) requireNotNull(destination) else startStateId,
        states = states.filterNot { it.id == stateId },
    )
}

@Serializable
data class LibraryCard(
    val id: String,
    val title: String,
    val stateId: String,
    val version: Long,
    val editable: Boolean? = null,
    val excerpt: String? = null,
)

@Serializable
data class LibraryBoard(val definition: LibraryDefinition, val cards: List<LibraryCard>)

@Serializable
data class LibraryImpact(
    val affectedCount: Int,
    val impactToken: String,
    val destinations: List<LibraryState>? = null,
    val definition: LibraryDefinition? = null,
)

@Serializable
data class LibraryLink(
    val definitionId: String,
    val stateId: String,
    val version: Long,
    val definition: LibraryDefinition? = null,
)

private val wire = Json { ignoreUnknownKeys = true }

internal fun libraryKey(value: String): String {
    require(value.isNotBlank() && value != "." && value != "..") { "잘못된 식별자입니다." }
    return value.encodeURLParameter()
}

private fun definitions(space: String) = "/api/spaces/${libraryKey(space)}/lifecycles"
private fun templates(space: String) = "/api/spaces/${libraryKey(space)}/templates"
private fun link(id: String) = "/api/documents/${libraryKey(id)}/lifecycle"
private fun removal(space: String, id: String, state: String) =
    "${definitions(space)}/${libraryKey(id)}/states/${libraryKey(state)}/removal"

private suspend inline fun <reified T> Server.readLibrary(path: String): T =
    wire.decodeFromJsonElement(requestJson(path))

// 같은 입력으로 통신 실패를 재시도할 때만 이전 작업 ID를 유지한다.
class LibraryOperation {
    private var previous: JsonObject? = null
    private var key = ""

    internal fun identify(body: JsonObject): JsonObject {
        if (previous != body) {
            key = Uuid.random().toString()
            previous = body
        }
        return JsonObject(body + ("opId" to JsonPrimitive(key)))
    }
}

suspend fun ClientStore.libraryTemplates(space: String): List<LibraryTemplate> =
    withRemote { readLibrary(templates(space)) }

suspend fun ClientStore.libraryTemplate(space: String, id: String, version: Long? = null): LibraryTemplate =
    withRemote {
        val query = version?.let { "?version=$it" }.orEmpty()
        val body = requestJson("${templates(space)}/${libraryKey(id)}$query").jsonObject
        require(body["blocks"] is JsonArray) { "템플릿 본문을 확인할 수 없습니다." }
        wire.decodeFromJsonElement(body)
    }

private fun JsonObjectBuilder.entry(id: String, version: Long, name: String, scope: String) {
    if (id.isNotEmpty()) {
        put("id", id)
        put("baseVersion", version)
    }
    require(name.isNotBlank()) { "이름을 입력하세요." }
    put("name", name.trim())
    put("scope", scope)
}

suspend fun ClientStore.saveLibraryTemplate(space: String, draft: LibraryTemplate, operation: LibraryOperation): LibraryTemplate =
    withRemote {
        require(!draft.builtIn) { "기본 제공 템플릿은 복제해 편집하세요." }
        val body = buildJsonObject {
            entry(draft.id, draft.version, draft.name, draft.scope)
            put("blocks", JsonArray(draft.blocks.map { it.payload() }))
        }
        wire.decodeFromJsonElement(requestJson(templates(space), HttpMethod.Put, operation.identify(body)))
    }

suspend fun ClientStore.libraryDefinitions(space: String, attachable: Boolean = false): List<LibraryDefinition> =
    withRemote { readLibrary(definitions(space) + if (attachable) "?attachable=true" else "") }

suspend fun ClientStore.libraryDefinition(space: String, id: String): LibraryDefinition =
    withRemote { readLibrary("${definitions(space)}/${libraryKey(id)}") }

suspend fun ClientStore.libraryBoard(space: String, id: String): LibraryBoard =
    withRemote { readLibrary("${definitions(space)}/${libraryKey(id)}/board") }

suspend fun ClientStore.saveLibraryDefinition(space: String, draft: LibraryDefinition, operation: LibraryOperation): LibraryDefinition =
    withRemote {
        require(!draft.builtIn && draft.start != null) { "시작 상태를 확인하세요." }
        val states = draft.states.map {
            require(it.name.isNotBlank() && it.meaning.isNotBlank()) { "상태 이름과 의미를 입력하세요." }
            it.copy(name = it.name.trim(), meaning = it.meaning.trim())
        }
        val body = buildJsonObject {
            entry(draft.id, draft.version, draft.name, draft.scope)
            put("startStateId", draft.startStateId)
            put("states", wire.encodeToJsonElement(states))
        }
        wire.decodeFromJsonElement(requestJson(definitions(space), HttpMethod.Put, operation.identify(body)))
    }

data class LibraryRemoval(val space: String, val base: LibraryDefinition, val stateId: String)

suspend fun ClientStore.libraryImpact(request: LibraryRemoval): LibraryImpact = withRemote {
    val path = removal(request.space, request.base.id, request.stateId)
    readLibrary("$path?version=${request.base.version}")
}

suspend fun ClientStore.removeLibraryState(
    request: LibraryRemoval,
    impact: LibraryImpact,
    destination: String?,
    operation: LibraryOperation,
): LibraryDefinition = withRemote {
    val base = request.base
    val remaining = impact.destinations ?: (impact.definition ?: base).states.filterNot { it.id == request.stateId }
    require(impact.impactToken.isNotBlank() && remaining.isNotEmpty()) { "제거 영향을 다시 확인하세요." }
    if (destination != null || impact.affectedCount > 0 || base.startStateId == request.stateId) {
        require(remaining.any { it.id == destination && it.id != request.stateId }) { "목적지를 선택하세요." }
    }
    val body = buildJsonObject {
        put("version", base.version)
        destination?.let { put("destinationId", it) }
        put("expectedAffectedCount", impact.affectedCount)
        put("impactToken", impact.impactToken)
    }
    val path = removal(request.space, base.id, request.stateId)
    val result = requestJson(path, HttpMethod.Post, operation.identify(body)) as? JsonObject
    val saved = result?.get("definition") as? JsonObject ?: result?.takeIf { "id" in it }
    if (saved == null) readLibrary("${definitions(request.space)}/${libraryKey(base.id)}") else wire.decodeFromJsonElement(saved)
}

suspend fun ClientStore.libraryLink(space: String, id: String): LibraryLink? = withRemote {
    val current = readLibrary<LibraryLink?>(link(id)) ?: return@withRemote null
    current.copy(definition = current.definition ?: readLibrary<LibraryDefinition>(
        "${definitions(space)}/${libraryKey(current.definitionId)}",
    ))
}

data class LibraryTarget(val definition: LibraryDefinition, val stateId: String) {
    init {
        require(definition.states.any { it.id == stateId }) { "상태를 다시 선택하세요." }
    }
}

suspend fun ClientStore.attachLibrary(
    document: ClientDocument,
    current: LibraryLink?,
    target: LibraryTarget,
    operation: LibraryOperation,
) = withRemote {
    val body = buildJsonObject {
        put("definitionId", target.definition.id)
        put("definitionVersion", target.definition.version)
        put("stateId", target.stateId)
        put("documentVersion", document.version)
        current?.let { put("expectedVersion", it.version) }
    }
    requestJson(link(document.id), HttpMethod.Put, operation.identify(body))
    Unit
}

suspend fun ClientStore.moveLibrary(card: LibraryCard, target: LibraryTarget, operation: LibraryOperation) = withRemote {
    require(card.editable != false) { "상태를 이동할 권한이 없습니다." }
    val body = buildJsonObject {
        put("definitionId", target.definition.id)
        put("definitionVersion", target.definition.version)
        put("expectedStateId", card.stateId)
        put("destinationId", target.stateId)
        put("version", card.version)
    }
    requestJson("${link(card.id)}/move", HttpMethod.Post, operation.identify(body))
    Unit
}
