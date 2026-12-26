package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import tools.jackson.databind.JsonNode
import xyz.robinjoon.agentdocs.workspace.application.model.FlowBlockData
import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.domain.document.Block
import xyz.robinjoon.agentdocs.workspace.domain.document.BlockId
import xyz.robinjoon.agentdocs.workspace.domain.document.FlowDesignBlock
import xyz.robinjoon.agentdocs.workspace.domain.document.markdown.BlockMarkdown

// The JSON form of a block the web editor sends and receives. Every response block also carries its hash, the same one
// the annotated markdown shows.
object BlockJson {
    fun write(block: Block): Map<String, Any?> =
        mapOf("id" to block.id.value, "type" to FlowBlockData.type(block), "hash" to BlockMarkdown.hash(block)) +
            FlowBlockData.fields(block)

    fun read(node: JsonNode): Block {
        val type = text(node, "type")
        val reader = readers[type] ?: throw InvalidRequestException("unknown block type $type")
        return reader(BlockId(text(node, "id")), node)
    }

    private val readers: Map<String, (BlockId, JsonNode) -> Block> =
        mapOf(
            "flowSettings" to FlowBlockJson::settings,
            "flowScreen" to FlowBlockJson::screen,
            "flowElement" to FlowBlockJson::element,
            "flowDesign" to { id, node -> FlowDesignBlock.parse(id, node.path("design").toString()) },
        )

    private fun text(
        node: JsonNode,
        field: String,
    ): String =
        node.get(field)?.takeIf(JsonNode::isString)?.stringValue() ?: throw InvalidRequestException("block field $field is required")
}
