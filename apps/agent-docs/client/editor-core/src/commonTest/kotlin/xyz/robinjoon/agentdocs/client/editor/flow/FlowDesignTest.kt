package xyz.robinjoon.agentdocs.client.editor.flow

import kotlin.test.*
import kotlinx.serialization.json.*

class FlowDesignTest {
    @Test
    fun stateOverridesAndAnnotationsPreserveBaseAndFutureFields() {
        val start = newFlow("desktop", "Q")
        val scope = FlowScope(start.last().design.flowId)
        val (added, target) = scope.addElement(start, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("desktop"), 40)
        val custom = scope.editNode(added, target, "library.future", JsonPrimitive("kept"))
        val blocks = custom.addState(scope.screen, "결과")
        val state = scope.copy(state = blocks.last().design.flowId)
        val edited = state.editNode(blocks, target, "library.text", JsonPrimitive("완료"))
        val annotated = state.annotate(edited, target, "완료") { it.field("description", "선택 결과") }
        fun part(at: FlowScope) = FlowScene(annotated, at).root!!.children.single().node.obj("library")
        assertEquals("버튼", part(scope).str("text"))
        assertEquals("완료", part(state).str("text"))
        assertEquals("kept", part(state).str("future"))
        assertEquals("선택 결과", state.annotations(annotated).getValue(target).design.str("description"))
        assertEquals("", scope.annotations(annotated).getValue(target).design.str("description"))
    }

    @Test
    fun codesDoNotRecycleAndStorageIdsDifferFromModelIds() {
        val first = newFlow("phone", "M")
        val base = first.last().design.flowId
        val pair = first.addScreen(base)
        val remaining = pair.removeScreen(pair.last().design.flowId)
        assertEquals("M-03", remaining.addScreen(base).last().design.str("code"))
        assertFailsWith<IllegalArgumentException> { remaining.removeScreen(base) }
        val changed = first.map { it.field("id", "storage" + it.flowId) }.modifyModel(base) { it.field("name", "수정") }
        assertEquals("storage$base", changed.last().flowId)
        assertEquals("수정", changed.last().design.str("name"))
        assertFailsWith<IllegalArgumentException> { newFlow("phone", "bad") }
    }

    @Test
    fun stateInsertDoesNotAlterBaseAndKeepsShapeGeometry() {
        val first = newFlow("phone", "A")
        val screen = first.last().design.flowId
        val all = first.addState(screen, "오류")
        val scope = FlowScope(screen, all.last().design.flowId)
        val (blocks, _) = scope.addElement(all, "star", JsonObject(emptyMap()), flowFrames.getValue("phone"), 20)
        assertTrue(FlowScene(blocks, FlowScope(screen)).root!!.children.isEmpty())
        assertEquals("star", FlowScene(blocks, scope).root!!.children.single().node.obj("geometry").kind)
    }
}
