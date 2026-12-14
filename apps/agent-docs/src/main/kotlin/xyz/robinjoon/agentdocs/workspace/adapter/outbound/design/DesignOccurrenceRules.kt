package xyz.robinjoon.agentdocs.workspace.adapter.outbound.design

import tools.jackson.databind.JsonNode
import xyz.robinjoon.agentdocs.workspace.application.model.DesignReference
import xyz.robinjoon.agentdocs.workspace.application.model.DesignReferenceHistory
import xyz.robinjoon.agentdocs.workspace.application.model.DesignValidationWarning
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException

internal object DesignOccurrenceRules {
    fun validate(
        root: JsonNode,
        previous: JsonNode?,
        library: DesignLibraryRules = DesignLibraryRules(root),
    ): List<DesignValidationWarning> {
        // Previous revisions only supply reference history. They may predate document themes.
        val prior = previous?.let { collect(it, DesignInputFacts(null), library) }.orEmpty()
        val facts = DesignInputFacts(DesignReferenceHistory(prior))
        collect(root, facts, library)
        return facts.warnings()
    }

    private fun collect(
        root: JsonNode,
        facts: DesignInputFacts,
        library: DesignLibraryRules,
    ): Set<DesignInputFact> {
        val blocks = root.path("blocks").associateBy { it.designString("id") }
        val inputs = DesignInputRules(facts)
        val declarations = DesignInputDeclarations(blocks, inputs)
        blocks.values.forEach { declarations.check(it) }
        val projections = DesignProjections(blocks, inputs, library)
        blocks.values.forEach { projections.check(it) }
        return facts.collected()
    }
}

internal typealias DesignInputFact = DesignReference<JsonNode>

internal class DesignInputFacts(
    private val history: DesignReferenceHistory<JsonNode>?,
) {
    private val unresolved = linkedSetOf<DesignValidationWarning>()
    private val seen = HashSet<DesignInputFact>()

    fun track(
        site: List<String>,
        value: JsonNode,
    ): DesignInputFact {
        val fact = DesignInputFact(site, value)
        if (history == null) seen.add(fact.copy(value = value.deepCopy()))
        return fact
    }

    fun missing(
        fact: DesignInputFact,
        reason: String,
    ) {
        if (history != null) unresolved.add(history.missing(fact, reason))
    }

    val checking: Boolean get() = history != null

    fun collected(): Set<DesignInputFact> = seen

    fun warnings(): List<DesignValidationWarning> = unresolved.toList()

    fun invalid(reason: String) {
        if (checking) throw InvalidDocumentException(reason)
    }
}

internal fun JsonNode.designString(name: String): String = path(name).asString("")

internal fun JsonNode.designFields(): Map<String, JsonNode> = properties().associate { it.key to it.value }

internal fun JsonNode.designProps(): Map<String, JsonNode> = path("props").associateBy { it.designString("id") }

internal fun JsonNode.isDesignBinding(): Boolean = isObject && (has("prop") || (has("repeat") && has("field")))

internal fun JsonNode.designChildren(): Sequence<JsonNode> =
    sequenceOf("children", "fallback", "template", "operands").flatMap { path(it).asSequence() } + listOfNotNull(get("source")).asSequence()
