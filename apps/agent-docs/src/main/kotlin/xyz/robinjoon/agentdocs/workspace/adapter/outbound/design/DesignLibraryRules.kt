package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode

internal object DesignLibraryRules {
    private val catalogs by lazy { DesignSystemResources.catalogs }

    fun validate(node: JsonNode) {
        val library = node.get("library") ?: return
        val spec = component(library)
        if (library.has("text")) requireText(spec)
        if (!node.path("children").isEmpty && !acceptsChildren(node)) designGraphError("library component cannot contain children")
        library.path("props").properties().forEach { (name, value) -> property(spec, name, value) }
    }

    fun acceptsChildren(node: JsonNode): Boolean {
        val library = node.get("library") ?: return true
        return component(library).designString("content") == "children"
    }

    fun validateEdit(
        node: JsonNode,
        path: String,
        value: JsonNode?,
    ) {
        val library = node.get("library") ?: designGraphError("library edits require a library component")
        val spec = component(library)
        if (path == "library.text") return requireText(spec)
        property(spec, path.removePrefix("library.props."), value)
    }

    private fun component(library: JsonNode): JsonNode {
        val key = library.designString("systemId") to library.designString("version")
        val catalog = catalogs[key] ?: designGraphError("unknown design system or version")
        return catalog.path("components").get(library.designString("component"))
            ?: designGraphError("unknown library component")
    }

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
}
