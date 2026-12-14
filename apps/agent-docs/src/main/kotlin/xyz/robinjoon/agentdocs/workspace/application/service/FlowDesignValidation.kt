package xyz.robinjoon.agentdocs.workspace.application.service

import xyz.robinjoon.agentdocs.workspace.application.port.output.FlowDesignValidator
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowSettings
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowWarning
import xyz.robinjoon.agentdocs.workspace.domain.document.InvalidDocumentException
import xyz.robinjoon.agentdocs.workspace.domain.document.LegacyFlowUpgrade

// Migrate inherited settings only. A new or explicitly changed theme must pass validation as submitted.
internal fun FlowDesignValidator.forWriting(
    blocks: List<Block>,
    previous: List<Block> = emptyList(),
    restoring: Boolean = false,
): List<Block> {
    if (blocks == previous) return blocks
    val legacy = blocks.firstOrNull() is FlowSettings
    val candidate = if (legacy) LegacyFlowUpgrade.convert(blocks, newDocument = previous.isEmpty()) else blocks
    val settings = candidate.firstOrNull() as? FlowDesignBlock ?: return blocks
    val old = previous.firstOrNull()
    val theme = settings.fields["theme"]
    if (!legacy && !restoring && !inheritsTheme(old, theme)) return candidate
    val reference = (theme as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }
    if (reference == null && settings.fields.containsKey("theme")) throw InvalidDocumentException("invalid design system theme")
    val target = writingTheme(reference)
    if (target == theme) return candidate
    return listOf(settings.withFields(settings.fields + ("theme" to target))) + candidate.drop(1)
}

private fun inheritsTheme(
    old: Block?,
    theme: Any?,
): Boolean =
    when (old) {
        is FlowSettings -> theme == null
        is FlowDesignBlock -> old.fields["theme"] == theme
        else -> false
    }

internal fun FlowDesignValidator.validateContent(
    id: DocumentId,
    blocks: List<Block>,
    previous: List<Block> = emptyList(),
): List<FlowWarning> {
    if (blocks == previous || blocks.none { it is FlowDesignBlock }) return emptyList()
    val design = blocks.filterIsInstance<FlowDesignBlock>()
    if (design.size != blocks.size) throw InvalidDocumentException("legacy and v4 design blocks cannot be mixed")
    val old = previous.filterIsInstance<FlowDesignBlock>()
    val warnings =
        validate(FlowDesignBlock.documentJson(id, design), old.takeIf { it.isNotEmpty() }?.let { FlowDesignBlock.documentJson(id, it) })
    val ids = design.associate { it.designId to it.id }
    return warnings.map { FlowWarning(ids.getValue(it.designId), it.code, it.detail) }
}
