package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.editor.preview.DiagramPreview

private val languages = linkedMapOf(
    "" to "일반 텍스트",
    "mermaid" to "다이어그램 (mermaid)",
    "math" to "수식 ($$)",
    "bash" to "Bash",
    "kotlin" to "Kotlin",
    "java" to "Java",
    "typescript" to "TypeScript",
    "javascript" to "JavaScript",
    "json" to "JSON",
    "yaml" to "YAML",
    "sql" to "SQL",
    "python" to "Python",
    "go" to "Go",
    "rust" to "Rust",
    "html" to "HTML",
    "css" to "CSS",
    "markdown" to "Markdown",
)

private enum class DiagramView(val label: String) {
    Code("코드"),
    Split("함께 보기"),
    Preview("미리보기"),
}

private val frame = RoundedCornerShape(6.dp)
private val mathLanguages = setOf("math", "latex", "katex")
private val EditorStyles.barText get() = small.copy(lineHeight = 20.4.sp, lineHeightStyle = code.lineHeightStyle)

@Composable
internal fun DiagramCodeBlock(controller: EditorController, block: DocBlock, clipboard: EditorClipboard) {
    val styles = rememberEditorStyles()
    val mermaid = block.language == "mermaid"
    val math = block.displayMath || block.language in mathLanguages
    var view by remember(block.id) {
        mutableStateOf(if (block.code.isBlank()) DiagramView.Split else DiagramView.Preview)
    }
    val caretHere by remember(controller, block.id) {
        derivedStateOf { controller.state.caret?.field?.blockId == block.id }
    }
    LaunchedEffect(caretHere, mermaid) {
        if (caretHere && mermaid && view == DiagramView.Preview) view = DiagramView.Split
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(frame).background(styles.sunken)
            .border(1.dp, styles.line, frame).padding(1.dp),
    ) {
        CodeBar(controller, block, view) { next ->
            if (next == DiagramView.Preview && caretHere) controller.leaveCode(block.id)
            view = next
        }
        HorizontalDivider(color = styles.line)
        if (!mermaid || view != DiagramView.Preview) CodeSource(controller, block, clipboard)
        if (mermaid && view != DiagramView.Code) {
            if (view == DiagramView.Split) HorizontalDivider(color = styles.line)
            DiagramPreview(block.code, "mermaid", Modifier.fillMaxWidth().background(styles.paper).padding(10.dp))
        } else if (math && !mermaid) {
            DiagramPreview(block.code, "math")
        }
    }
}

// 숨긴 입력란이 포커스를 다시 요청해 곧바로 함께 보기로 돌아가는 일을 막는다.
private fun EditorController.leaveCode(id: String) {
    if (focusTarget?.blockId == id) focusTarget = null
    apply(Edit(state.copy(selection = null, storedMarks = null), EditKind.Selection))
}

@Composable
private fun CodeBar(controller: EditorController, block: DocBlock, view: DiagramView, change: (DiagramView) -> Unit) {
    val language = block.language.ifEmpty { if (block.displayMath) "math" else "" }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(end = 8.dp)) {
            if (controller.readOnly) {
                Text(languages[language] ?: language, style = rememberEditorStyles().barText)
            } else {
                LanguageMenu(language) { value ->
                    if (value == "mermaid") change(DiagramView.Split)
                    controller.run { engine, state -> engine.setCodeLanguage(state, block.id, value) }
                }
            }
        }
        if (language == "mermaid") DiagramTabs(view, change)
    }
}

@Composable
private fun LanguageMenu(language: String, choose: (String) -> Unit) {
    val styles = rememberEditorStyles()
    var open by remember { mutableStateOf(false) }
    val options = if (language in languages) languages else mapOf(language to language) + languages
    Box {
        Row(
            Modifier.semantics { contentDescription = "코드 언어" }
                .pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.DropdownList) { open = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(options.getValue(language), style = styles.barText)
            Canvas(Modifier.size(10.dp)) {
                drawLine(styles.muted, Offset(size.width * .15f, size.height * .32f), center.copy(y = size.height * .68f), 1.2.dp.toPx())
                drawLine(styles.muted, center.copy(y = size.height * .68f), Offset(size.width * .85f, size.height * .32f), 1.2.dp.toPx())
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((value, label) in options) {
                DropdownMenuItem(
                    text = { Text(label, style = styles.menu) },
                    modifier = Modifier.semantics { selected = value == language },
                    onClick = {
                        open = false
                        if (value != language) choose(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun DiagramTabs(view: DiagramView, change: (DiagramView) -> Unit) {
    val styles = rememberEditorStyles()
    Row(
        Modifier.semantics { contentDescription = "다이어그램 보기" }
            .border(1.dp, styles.line, frame).padding(3.dp),
    ) {
        for (option in DiagramView.entries) {
            val active = view == option
            Text(
                option.label,
                modifier = Modifier.clip(RoundedCornerShape(4.dp))
                    .background(if (active) styles.paper else Color.Transparent)
                    .drawBehind {
                        if (active) drawLine(styles.action, Offset(0f, size.height), Offset(size.width, size.height), 4.dp.toPx())
                    }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .selectable(active, role = Role.Button) { change(option) }
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                style = styles.barText.copy(
                    color = if (active) styles.action else styles.muted,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                ),
            )
        }
    }
}

@Composable
private fun CodeSource(controller: EditorController, block: DocBlock, clipboard: EditorClipboard) {
    val styles = rememberEditorStyles()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        EditorTextField(
            controller, FieldRef(block.id), RichText.plain(block.code), styles.code, clipboard,
            Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth),
            plain = true,
        )
    }
}
