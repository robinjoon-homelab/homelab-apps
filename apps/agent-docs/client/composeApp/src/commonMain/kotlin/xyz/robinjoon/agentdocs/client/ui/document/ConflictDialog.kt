package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

/**
 * Save conflict, the web's "저장 충돌 · 내 버전 선택": both versions of each overlapping block side by side
 * with nothing chosen, bulk buttons that only change the selection, and "선택대로 저장" enabled once every
 * block (and the order, when both sides reordered) has a choice.
 */
@Composable
fun ConflictDialog(
    merge: BlockMerge,
    onResolve: (Map<String, Side>, Side?) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = remember(merge) { mutableStateMapOf<String, Side>() }
    var order by remember(merge) { mutableStateOf<Side?>(null) }
    val complete = merge.conflicts.all { it.id in choices } && (!merge.orderConflict || order != null)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(16.dp),
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 760.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("저장 충돌 · 내 버전 선택", style = MaterialTheme.typography.titleLarge)
                Text(
                    "다른 곳에서 같은 블록을 바꿨습니다. 블록마다 남길 내용을 고르세요. 입력은 고르기 전까지 그대로 남습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { merge.conflicts.forEach { choices[it.id] = Side.MINE } }) { Text("모두 내 입력") }
                    OutlinedButton(onClick = { merge.conflicts.forEach { choices[it.id] = Side.THEIRS } }) { Text("모두 현재 내용") }
                }
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (merge.orderConflict) {
                        item {
                            ChoiceRow(
                                title = "블록 순서",
                                mine = "내가 바꾼 순서",
                                theirs = "현재 문서의 순서",
                                selected = order,
                                onSelect = { order = it },
                            )
                        }
                    }
                    items(merge.conflicts, key = { it.id }) { conflict ->
                        ChoiceRow(
                            title = conflict.label(),
                            mine = conflict.mine.describe(),
                            theirs = conflict.theirs.describe(),
                            selected = choices[conflict.id],
                            onSelect = { choices[conflict.id] = it },
                            mineDeleted = conflict.mine == null,
                            theirsDeleted = conflict.theirs == null,
                        )
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = onDismiss) { Text("나중에") }
                    Button(onClick = { onResolve(choices.toMap(), order) }, enabled = complete) { Text("선택대로 저장") }
                }
            }
        }
    }
}

private fun BlockConflict.label(): String {
    val any = mine ?: theirs ?: base
    return if (any == null) "블록" else "${blockKindLabel(any)} 블록"
}

private fun EditorBlock?.describe(): String = this?.let { plainText(it).ifBlank { "(빈 ${blockKindLabel(it)})" } } ?: "삭제됨"

@Composable
private fun ChoiceRow(
    title: String,
    mine: String,
    theirs: String,
    selected: Side?,
    onSelect: (Side) -> Unit,
    mineDeleted: Boolean = false,
    theirsDeleted: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Option("내 입력", mine, selected == Side.MINE, mineDeleted, Modifier.weight(1f)) { onSelect(Side.MINE) }
            Option("현재 내용", theirs, selected == Side.THEIRS, theirsDeleted, Modifier.weight(1f)) { onSelect(Side.THEIRS) }
        }
    }
}

@Composable
private fun Option(label: String, text: String, selected: Boolean, deleted: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = if (selected) colors.primaryContainer else colors.surface),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = if (deleted) FontStyle.Italic else FontStyle.Normal,
                    color = if (deleted) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
