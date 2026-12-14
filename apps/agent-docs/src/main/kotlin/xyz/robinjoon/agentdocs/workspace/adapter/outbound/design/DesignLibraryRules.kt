package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode

internal class DesignLibraryRules(
    document: JsonNode,
    private val catalogs: Map<Pair<String, String>, JsonNode> = installed,
) {
    private val theme = catalog(document.path("blocks").path(0).path("theme"))
    private val primitives = theme.path("primitives")

    init {
        if (!DesignSystemResources.supportsWriting(theme)) designGraphError("document theme lacks a primitive catalog or sizing modes")
    }

    fun validate(node: JsonNode) {
        val kind = node.designString("kind")
        // Slots and repeats describe where to expand their children. They render no layer of their own.
        if (kind == "slot" || kind == "repeat") return
        if (!primitives.path(kind).isObject) designGraphError("unregistered design primitive")
        if (kind == "instance") {
            val reference = node.path("component")
            val id = reference.stringValue(null) ?: reference.designString("unresolvedName")
            validateComponentId(id)
            validateSlot(node, node.path("slots"))
            node.path("inputs").properties().forEach { (key, value) -> validateWireInput(node, key, value) }
        }
        validateFields(node)
        val library = node.get("library") ?: return
        for (spec in specifications(library)) {
            if (library.has("text")) requireText(spec)
            if (!node.path("children").isEmpty && spec.designString("content") != "children") {
                designGraphError("library component cannot contain children")
            }
            library.path("props").properties().forEach { (name, value) -> property(spec, name, value) }
        }
    }

    // Wire inputs must satisfy the catalog even when an earlier revision contained the same invalid choice.
    fun validateWireInput(
        instance: JsonNode,
        name: String,
        value: JsonNode,
    ) {
        val id = instance.designString("component")
        if (!id.startsWith("wire:")) return
        val rule =
            theme
                .path("elements")
                .path(id.removePrefix("wire:"))
                .path("props")
                .get(name)
                ?: designGraphError("unregistered wire input")
        if (!value.isDesignBinding() && rule.designString("type") == "enum" && rule.path("options").none { it.get("value") == value }) {
            designGraphError("invalid wire input choice")
        }
    }

    fun validateSlot(
        instance: JsonNode,
        slots: JsonNode,
    ) {
        val id = instance.designString("component")
        if (!id.startsWith("wire:")) return
        val element = theme.path("elements").path(id.removePrefix("wire:"))
        slots.properties().forEach { (name, children) ->
            val slot = element.path("slots").get(name) ?: designGraphError("unknown wire slot")
            if (children.any { it.path("kind") != slot.path("type") }) designGraphError("invalid wire slot content")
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

    fun validateDefinition(component: JsonNode) {
        val id = component.designString("id")
        validateComponentId(id)
        if (!id.startsWith("wire:")) return
        val element = theme.path("elements").path(id.removePrefix("wire:"))
        val declared = component.designProps()
        val slots = element.path("slots").designFields()
        val properties = element.path("props").designFields()
        val required = properties.filterNot { it.value.path("optional").booleanValue(false) }.keys + slots.keys
        if (!declared.keys.containsAll(required) || !(properties.keys + slots.keys).containsAll(declared.keys)) {
            designGraphError("invalid wire properties")
        }
        properties.forEach { (name, rule) -> declared[name]?.let { validateWireProperty(it, rule) } }
        slots.keys.forEach { name ->
            if (declared.getValue(name).designString("type") != "slot") designGraphError("invalid wire slot")
        }
    }

    private fun validateWireProperty(
        prop: JsonNode,
        rule: JsonNode,
    ) {
        val type =
            when (rule.designString("type")) {
                "string" -> "text"
                "enum" -> "choice"
                else -> rule.designString("type")
            }
        if (prop.designString("type") != type) designGraphError("invalid wire property type")
        val choices = prop.path("choices").mapTo(mutableSetOf()) { it.designString("id") }
        val allowed = rule.path("options").mapTo(mutableSetOf()) { it.designString("value") }
        if (allowed != choices) designGraphError("invalid wire choices")
        val fields = prop.path("fields").associateBy { it.designString("id") }
        val expected = rule.path("fields").designFields()
        if (fields.keys != expected.keys) designGraphError("invalid wire list fields")
        expected.forEach { (key, field) -> validateWireProperty(fields.getValue(key), field) }
    }

    private fun validateComponentId(id: String) {
        if (id.startsWith("wire:") && !theme.path("elements").path(id.removePrefix("wire:")).isObject) {
            designGraphError("unregistered wire element")
        }
    }

    // Check declarations too, including inactive variants and edits superseded by later state changes.
    fun validatePatch(operation: JsonNode) {
        operation.get("fields")?.let(::validateFields)
        operation.get("set")?.let(::validateFields)
        if (operation.designString("op") != "leaf") return
        val value = operation.path("value")
        when (operation.designString("path")) {
            "geometry" -> validateShape(value)
            "size" -> validateSize(value)
            "size.x", "size.y" -> validateAxis(value)
            "size.x.percent", "size.y.percent" -> validatePercent(value)
            "size.x.mode", "size.y.mode" -> validateSizingMode(value)
        }
    }

    private fun validateFields(fields: JsonNode) {
        fields.get("geometry")?.let(::validateShape)
        fields.get("size")?.let(::validateSize)
    }

    private fun validateShape(geometry: JsonNode) {
        if (primitives.path("shape").path("shapes").none { it == geometry.get("kind") }) {
            designGraphError("unregistered shape geometry")
        }
    }

    private fun validateSize(size: JsonNode) {
        size.values().forEach(::validateAxis)
    }

    private fun validateAxis(axis: JsonNode) {
        validateSizingMode(axis.path("mode"))
        axis.get("percent")?.let(::validatePercent)
    }

    private fun validatePercent(value: JsonNode) {
        if (value.asDouble() < 0) designGraphError("size percentage must be nonnegative")
    }

    private fun validateSizingMode(mode: JsonNode) {
        if (theme.path("sizing").none { it == mode }) designGraphError("unregistered sizing mode")
    }

    private fun specifications(library: JsonNode): List<JsonNode> {
        // A pin records the original component contract in addition to the active theme.
        val pin = if (library.has("systemId") || library.has("version")) catalog(library) else null
        val systems = listOfNotNull(theme, pin?.takeUnless { it === theme })
        val component = library.designString("component")
        return systems.map { it.path("components").get(component) ?: designGraphError("unknown library component") }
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
        val installed by lazy { DesignSystemResources.catalogs }
    }
}
