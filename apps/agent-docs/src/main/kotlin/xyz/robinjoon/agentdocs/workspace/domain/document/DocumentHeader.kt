package xyz.robinjoon.agentdocs.workspace.domain.document

import xyz.robinjoon.agentdocs.workspace.domain.SpaceId

// The metadata shown as front matter: the space, the path inside it, the title, and the labels.
data class DocumentHeader(
    val spaceId: SpaceId,
    val path: DocumentPath,
    val title: String,
    val properties: DocumentProperties,
    val type: String = FLOW,
) {
    init {
        if (type != FLOW && type != ORDINARY) throw InvalidDocumentException("unknown document type")
        if (title.isBlank() || title.length > MAX_TITLE_LENGTH || title != title.trim() || title.contains('\n')) {
            throw InvalidDocumentException("title must be one trimmed line of 1 to $MAX_TITLE_LENGTH characters")
        }
    }

    companion object {
        // 만들고 고치는 문서는 모두 화면 흐름이다. 일반 문서는 에이전트가 읽기만 하도록 저장된 채로 남아 있다.
        const val FLOW = "flow"
        const val ORDINARY = "doc"
        const val MAX_TITLE_LENGTH = 200
    }
}
