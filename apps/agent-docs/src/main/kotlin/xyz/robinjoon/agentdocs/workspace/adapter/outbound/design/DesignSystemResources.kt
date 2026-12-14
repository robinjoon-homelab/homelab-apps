package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

internal object DesignSystemResources {
    private val json = JsonMapper.builder().build()
    private val index = read("registry.json")
    private val byVersion = loadCatalogs()

    val registry: JsonNode get() = index.deepCopy()
    val catalogs: Map<Pair<String, String>, JsonNode> get() = byVersion.mapValues { it.value.deepCopy() }

    fun writingTheme(previous: Map<String, Any?>?): Map<String, String> {
        val defaults = index.path("documentTheme")
        val selected =
            if (previous == null) {
                byVersion[defaults.designString("id") to defaults.designString("version")]
                    ?: designGraphError("unknown default document theme")
            } else {
                compatibleTheme(previous)
            }
        if (!supportsWriting(selected)) designGraphError("document theme lacks a primitive catalog or sizing modes")
        return mapOf("systemId" to selected.designString("systemId"), "version" to selected.designString("version"))
    }

    fun supportsWriting(catalog: JsonNode): Boolean {
        val primitives = catalog.path("primitives")
        val sizing = catalog.path("sizing")
        return supportsThemes(catalog) && primitives.isObject && !primitives.isEmpty && sizing.isArray && !sizing.isEmpty
    }

    private fun compatibleTheme(previous: Map<String, Any?>): JsonNode {
        if (previous.keys != setOf("systemId", "version")) designGraphError("invalid document theme")
        val id = previous["systemId"] as? String ?: designGraphError("invalid design system id")
        val version = previous["version"] as? String ?: designGraphError("invalid design system version")
        val original = byVersion[id to version] ?: designGraphError("unknown design system or version")
        if (!supportsThemes(original)) designGraphError("design system does not support document themes")
        if (supportsWriting(original)) return original
        return byVersion.values
            .filter { it.designString("systemId") == id && supportsWriting(it) }
            .maxWithOrNull(compareBy({ it.versionPart(0) }, { it.versionPart(1) }, { it.versionPart(2) }))
            ?: designGraphError("no compatible document theme")
    }

    private fun supportsThemes(catalog: JsonNode): Boolean {
        val contract = catalog.path("themeContract")
        return contract.isInt && contract.intValue() == 1
    }

    private fun JsonNode.versionPart(index: Int) = designString("version").split('.')[index].toBigInteger()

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
