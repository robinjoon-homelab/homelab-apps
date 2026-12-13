package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import tools.jackson.databind.JsonNode
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException

// REST and MCP expose the same bundled versions that the document validator accepts.
class DesignSystems(
    private val registry: JsonNode,
    private val catalogs: Map<Pair<String, String>, JsonNode>,
) {
    fun read(
        systemId: String?,
        version: String?,
        component: String?,
    ): Map<String, Any> {
        if (systemId == null && version == null && component == null) {
            return mapOf("default" to registry.path("default").deepCopy(), "systems" to registry.path("systems").deepCopy())
        }
        if (systemId == null || version == null) {
            throw InvalidRequestException("Provide systemId and version together")
        }
        val catalog =
            catalogs[systemId to version]
                ?: throw InvalidRequestException("Unknown design system or version", "Select an exact systemId and version from the list")
        val components = catalog.path("components")
        return mapOf(
            "systemId" to catalog.path("systemId"),
            "version" to catalog.path("version"),
            "label" to catalog.path("label"),
            "name" to catalog.path("name"),
            "components" to if (component == null) components.deepCopy() else select(components, component),
        )
    }

    private fun select(
        components: JsonNode,
        component: String,
    ): Map<String, JsonNode> {
        val spec =
            components.get(component)
                ?: throw InvalidRequestException("Unknown design component", "Omit component to list the components in this version")
        return mapOf(component to spec.deepCopy())
    }
}
