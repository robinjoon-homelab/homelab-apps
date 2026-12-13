package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode

internal class DesignLibraryRules(
    document: JsonNode,
) {
    private val theme =
        document
            .path("blocks")
            .path(0)
            .get("theme")
            ?.let(::themeCatalog)

    fun validate(node: JsonNode) {
        val library = node.get("library") ?: return
        for (spec in specifications(library)) {
            if (library.has("text")) requireText(spec)
            if (!node.path("children").isEmpty && spec.designString("content") != "children") {
                designGraphError("library component cannot contain children")
            }
            library.path("props").properties().forEach { (name, value) -> property(spec, name, value) }
        }
    }

    fun acceptsChildren(node: JsonNode): Boolean {
        val library = node.get("library") ?: return true
        return specifications(library).all { it.designString("content") == "children" }
    }

    fun validateEdit(
        node: JsonNode,
        path: String,
        value: JsonNode?,
    ) {
        val library = node.get("library") ?: designGraphError("library edits require a library component")
        for (spec in specifications(library)) {
            if (path == "library.text") requireText(spec) else property(spec, path.removePrefix("library.props."), value)
        }
    }

    fun identity(library: JsonNode): List<String> {
        val system = theme ?: library
        return listOf(system.designString("systemId"), system.designString("version"), library.designString("component"))
    }

    private fun specifications(library: JsonNode): List<JsonNode> {
        // Pinned components and their edits must remain valid when the document theme is removed.
        val pin = if (library.has("systemId") || library.has("version")) catalog(library) else null
        val systems = listOfNotNull(theme, pin?.takeUnless { it === theme })
        if (systems.isEmpty()) designGraphError("library component requires a document theme or a pinned design system")
        val component = library.designString("component")
        return systems.map { it.path("components").get(component) ?: designGraphError("unknown library component") }
    }

    private fun themeCatalog(reference: JsonNode): JsonNode {
        val system = catalog(reference)
        val contract = system.path("themeContract")
        if (!contract.isInt || contract.intValue() != 1) designGraphError("design system does not support document themes")
        return system
    }

    private fun catalog(reference: JsonNode): JsonNode =
        catalogs[reference.designString("systemId") to reference.designString("version")]
            ?: designGraphError("unknown design system or version")

    private fun requireText(spec: JsonNode) {
        if (spec.designString("content") != "text") designGraphError("library component cannot contain text")
    }

    private fun property(
        spec: JsonNode,
        name: String,
        value: JsonNode?,
    ) {
        val rule = spec.path("props").get(name) ?: designGraphError("unknown library property")
        if (value == null) return
        val valid =
            when (rule.designString("type")) {
                "enum" -> rule.path("options").any { it.get("value") == value }
                "string" -> value.isString
                "boolean" -> value.isBoolean
                else -> false
            }
        if (!valid) designGraphError("invalid library property value")
    }

    private companion object {
        val catalogs by lazy { DesignSystemResources.catalogs }
    }
}
