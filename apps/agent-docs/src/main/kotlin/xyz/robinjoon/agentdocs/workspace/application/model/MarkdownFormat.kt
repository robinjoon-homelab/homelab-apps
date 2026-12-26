package xyz.robinjoon.agentdocs.workspace.application.model

enum class MarkdownFormat {
    // Front matter and a "<!-- b:id h:hash -->" annotation before each block, for agents that edit.
    ANNOTATED,

    // The same markdown without annotations, for reading.
    PLAIN,

    // One line per block with its id, type, and size, for finding a screen in a large document.
    OUTLINE,
}
