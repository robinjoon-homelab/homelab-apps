package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ui.common.DOCUMENT_STATUSES
import xyz.robinjoon.agentdocs.client.ui.common.statusLabel
import xyz.robinjoon.agentdocs.client.ui.navigation.pathProblem

/** The document fields [MetaDialog] edits. */
data class DocumentMeta(val title: String, val path: String, val status: String, val tags: List<String>) {
    /** [current] with only the fields that differ from [opened], so a field changed elsewhere meanwhile stays. */
    fun applyTo(current: ClientDocument, opened: DocumentMeta): ClientDocument = current.copy(
        summary = current.summary.copy(
            title = if (title == opened.title) current.title else title,
            path = if (path == opened.path) current.summary.path else path,
        ),
        status = if (status == opened.status) current.status else status,
        tags = if (tags == opened.tags) current.tags else tags,
    )

    /** The fields edited here that hold neither what was [opened] nor the value asked for, as [current] has them. */
    fun overlaps(current: DocumentMeta, opened: DocumentMeta): List<String> {
        fun lost(value: (DocumentMeta) -> Any) = value(this) != value(opened) && value(current) != value(opened) && value(current) != value(this)
        return listOfNotNull(
            if (lost { it.title }) "제목 ${current.title}" else null,
            if (lost { it.path }) "경로 ${current.path}" else null,
            if (lost { it.status }) "상태 ${statusLabel(current.status)}" else null,
            if (lost { it.tags }) "태그 ${current.tags.joinToString().ifEmpty { "없음" }}" else null,
        )
    }

    companion object {
        fun of(document: ClientDocument) =
            DocumentMeta(document.title, document.summary.path, document.status, document.tags)
    }
}

/** Edits a document's title, path, status and tags together. [problem] tells why the last try was not saved. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetaDialog(meta: DocumentMeta, problem: String, busy: Boolean, onApply: (DocumentMeta) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(meta.title) }
    var path by remember { mutableStateOf(meta.path) }
    var status by remember { mutableStateOf(meta.status) }
    var tags by remember { mutableStateOf(meta.tags.joinToString(", ")) }
    val invalidPath = pathProblem(path.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("문서 정보") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("제목") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("경로") },
                    singleLine = true,
                    isError = invalidPath != null,
                    supportingText = { Text(invalidPath ?: "앞부분은 상위 경로입니다.") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("상태", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DOCUMENT_STATUSES.forEach { value ->
                        FilterChip(selected = status == value, onClick = { status = value }, label = { Text(statusLabel(value)) })
                    }
                }
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("태그") },
                    supportingText = { Text("쉼표로 구분합니다.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && title.isNotBlank() && invalidPath == null,
                onClick = {
                    onApply(
                        DocumentMeta(
                            title = title.trim(),
                            path = path.trim(),
                            status = status,
                            tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                        ),
                    )
                },
            ) { Text("적용") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
