package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import tools.jackson.databind.JsonNode
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentCreationDraft
import xyz.robinjoon.agentdocs.workspace.application.model.DocumentPlacement
import xyz.robinjoon.agentdocs.workspace.application.model.FlowDraftContent
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentPath
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentProperties
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentStatus
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.MarkdownReader

internal object DocumentCreationJson {
    // The server picks a free path below the parent the writer names.
    fun choosesPath(body: JsonNode): Boolean = body.hasNonNull("parentPath")

    fun draft(body: JsonNode): DocumentCreationDraft =
        DocumentCreationDraft(
            DocumentPlacement(
                Wire.optional(body, "path")?.let(::DocumentPath),
                Wire.optional(body, "parentPath")?.let(::DocumentPath),
                Wire.optional(body, "title"),
            ),
            properties(body),
            blocks(body),
        )

    fun properties(body: JsonNode): DocumentProperties =
        DocumentProperties.of(
            Wire.strings(body.get("tags")),
            Wire.optional(body, "status")?.let(Wire::status) ?: DocumentStatus.DRAFT,
            Wire.optional(body, "assignee"),
        )

    fun blocks(body: JsonNode): List<Block> {
        val type = Wire.optional(body, "type") ?: DocumentHeader.FLOW
        if (type != DocumentHeader.FLOW) throw InvalidRequestException("type must be flow", "only screen flows can be created")
        val markdown = Wire.optional(body, "markdown")
        val native = nativeBlocks(body, markdown)
        if (native.isNotEmpty()) return native
        return FlowDraftContent.markdown(
            MarkdownReader.readBlocks(markdown.orEmpty()),
            Wire.optional(body, "frame") ?: "phone",
            Wire.optional(body, "idPrefix") ?: "M",
        )
    }

    private fun nativeBlocks(
        body: JsonNode,
        markdown: String?,
    ): List<Block> {
        val raw = body.get("blocks")?.takeUnless(JsonNode::isNull) ?: return emptyList()
        if (markdown != null) throw InvalidRequestException("provide either blocks or markdown")
        if (!raw.isArray) throw InvalidRequestException("blocks must be an array")
        return raw.values().map(BlockJson::read)
    }
}
