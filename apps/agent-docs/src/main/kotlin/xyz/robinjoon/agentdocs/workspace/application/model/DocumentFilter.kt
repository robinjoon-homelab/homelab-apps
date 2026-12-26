package xyz.robinjoon.agentdocs.workspace.application.model

import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentStatus

// folder limits the list to documents whose path starts with that folder. ordinary also lists the ordinary documents that
// agents can still read; the web and REST never ask for them.
data class DocumentFilter(
    val status: DocumentStatus?,
    val tag: String?,
    val folder: String?,
    val trashed: Boolean,
    val after: DocumentListPosition? = null,
    val ordinary: Boolean = false,
) {
    companion object {
        val active = DocumentFilter(null, null, null, false)
    }
}
