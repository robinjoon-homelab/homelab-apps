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
        if (systemId == null && version == null && component == null) return listing()
        if (systemId == null || version == null) {
            throw InvalidRequestException("Provide systemId and version together")
        }
        val catalog =
            catalogs[systemId to version]
                ?: throw InvalidRequestException("Unknown design system or version", "Select an exact systemId and version from the list")
        return details(catalog, component)
    }

    private fun details(
        catalog: JsonNode,
        component: String?,
    ): Map<String, Any> =
        buildMap {
            val components = catalog.path("components")
            putAll(identity(catalog))
            put("name", catalog.path("name"))
            put("components", if (component == null) components.deepCopy() else select(components, component))
            if (isTheme(catalog)) putAll(themeDetails(catalog, component))
        }

    private fun themeDetails(
        catalog: JsonNode,
        component: String?,
    ): Map<String, JsonNode> =
        buildMap {
            put("themeContract", catalog.path("themeContract"))
            if (component != null) return@buildMap
            put("elements", catalog.path("elements").deepCopy())
            if (hasPrimitives(catalog)) {
                put("primitives", catalog.path("primitives").deepCopy())
                put("sizing", catalog.path("sizing").deepCopy())
            }
        }

    private fun listing(): Map<String, Any> =
        mapOf(
            "default" to registry.path("default").deepCopy(),
            "documentTheme" to registry.path("documentTheme").deepCopy(),
            "themes" to catalogs.values.filter { isTheme(it) && hasPrimitives(it) }.map(::identity),
            "systems" to registry.path("systems").deepCopy(),
        )

    private fun identity(catalog: JsonNode): Map<String, JsonNode> =
        mapOf("systemId" to catalog.path("systemId"), "version" to catalog.path("version"), "label" to catalog.path("label"))

    private fun isTheme(catalog: JsonNode): Boolean {
        val contract = catalog.path("themeContract")
        return contract.isInt && contract.intValue() == 1
    }

    private fun hasPrimitives(catalog: JsonNode): Boolean {
        val primitives = catalog.path("primitives")
        val sizing = catalog.path("sizing")
        return primitives.isObject && !primitives.isEmpty && sizing.isArray && !sizing.isEmpty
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
