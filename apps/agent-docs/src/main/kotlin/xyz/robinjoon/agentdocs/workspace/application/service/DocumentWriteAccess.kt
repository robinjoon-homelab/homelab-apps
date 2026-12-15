package xyz.robinjoon.agentdocs.workspace.application.service

import xyz.robinjoon.agentdocs.workspace.application.model.InvalidRequestException
import xyz.robinjoon.agentdocs.workspace.domain.document.Document

internal fun Document.requireOutsideTrash() {
    if (isTrashed) throw InvalidRequestException("a document in the trash is read-only", "restore the document first")
}
