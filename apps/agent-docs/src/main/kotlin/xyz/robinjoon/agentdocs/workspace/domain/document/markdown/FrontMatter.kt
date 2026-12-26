package xyz.robinjoon.agentdocs.workspace.domain.document.markdown

import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentHeader
import xyz.robinjoon.agentdocs.workspace.domain.document.DocumentId
import xyz.robinjoon.agentdocs.workspace.domain.space.SpaceSlug

// The "key: value" lines between the leading "---" fences of every document an agent reads. The content version stays
// stable when pending input is confirmed without changing the body.
class FrontMatter(
    private val id: DocumentId,
    private val header: DocumentHeader,
    private val version: Int,
) {
    fun render(
        space: SpaceSlug,
        frame: String? = null,
        idPrefix: String? = null,
    ): String =
        listOfNotNull(
            "id" to id.toString(),
            "space" to space.value,
            "path" to header.path.value,
            "title" to quote(header.title),
            "type" to header.type,
            frame?.let { "frame" to it },
            idPrefix?.let { "idPrefix" to quote(it) },
            "status" to
                header.properties.status.name
                    .lowercase(),
            "tags" to header.properties.tags.joinToString(", ", "[", "]"),
            header.properties.assignee?.let { "assignee" to it },
            "version" to version.toString(),
        ).joinToString("\n", "---\n", "\n---\n\n") { (key, value) -> "$key: $value" }

    private fun quote(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
