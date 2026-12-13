package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

internal object DesignSystemResources {
    private val json = JsonMapper.builder().build()
    private val index = read("registry.json")
    private val byVersion = loadCatalogs()

    val registry: JsonNode get() = index.deepCopy()
    val catalogs: Map<Pair<String, String>, JsonNode> get() = byVersion.mapValues { it.value.deepCopy() }

    // Only bundled registry entries select resources. A document never supplies a classpath location.
    private fun loadCatalogs(): Map<Pair<String, String>, JsonNode> {
        check(index.path("systems").isArray)
        val entries = index.path("systems")
        val catalogs =
            entries.associate { system ->
                val id = system.designString("id")
                val version = system.designString("version")
                check(id.isNotBlank() && version.isNotBlank())
                val catalog = read("$id/$version/catalog.json")
                check(catalog.designString("systemId") == id && catalog.designString("version") == version)
                check(catalog.path("components").isObject)
                (id to version) to catalog
            }
        check(catalogs.size == entries.size())
        return catalogs
    }

    private fun read(file: String): JsonNode {
        val resource = checkNotNull(DesignSystemResources::class.java.getResourceAsStream("/design-systems/$file"))
        val value = resource.use { json.readTree(it) }
        check(value.path("schemaVersion").intValue() == 1)
        return value
    }
}
