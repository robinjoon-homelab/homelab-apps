package xyz.robinjoon.agentdocs.workspace.application.model

// One response worth of a document. nextCursor is set when more text remains; pass it back to read on.
data class MarkdownChunk(
    val document: DocumentHead,
    val text: String,
    val nextCursor: Int?,
    val totalBlocks: Int,
)
