package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*
import kotlin.test.*

class FlowProjectionTest {
    @Test
    fun opposingOrScaledAnchorsTakePriorityOverFixedSize() {
        assertEquals(AxisPlacement(20f, 430f), json("""{"start":20,"end":50}""").placement(500f))
        assertEquals(AxisPlacement(-24f, null), json("""{"end":24}""").placement(500f))
        assertEquals(AxisPlacement(50f, 200f),
            json("""{"scale":{"parentExtent":100,"start":10,"extent":40}}""").placement(500f))
        assertEquals(AxisPlacement(0f, null),
            json("""{"scale":{"parentExtent":0,"start":10,"extent":40}}""").placement(500f))
    }

    @Test
    fun insertsIntoSelectedStackAndSnapsFreeLayers() {
        val first = newFlow("phone", "M")
        val scope = FlowScope(first.last().design.flowId)
        val frame = flowFrames.getValue("phone")
        val empty = JsonObject(emptyMap())
        val (parent, _) = scope.addElement(first, "hl-stack", empty, frame, 18)
        val stack = FlowScene(parent, scope).root!!.children.single()
        val (content, target) = scope.addElement(parent, "plain-text", empty, frame, 24, stack)
        val child = FlowScene(content, scope).root!!.children.single().children.single()
        assertEquals(target, child.target)
        assertNull(child.node["position"])
        assertEquals("fill", child.node.obj("size").obj("x").str("mode"))
        val box = FlowRect(20, 20, 80, 60)
        val other = listOf(FlowRect(35, 64, 20, 20))
        assertEquals(35, box.snapped(13f, 0f, other, frame, false).x)
        assertEquals(33, box.snapped(13f, 0f, other, frame, true).x)
    }

    @Test
    fun duplicationRewritesOnlyLocalAddresses() {
        val initial = newFlow("phone", "M")
        val scope = FlowScope(initial.last().design.flowId)
        val (base, target) = scope.addElement(initial, "wa-button", JsonObject(emptyMap()), flowFrames.getValue("phone"), 20)
        val original = scope.annotate(base, target, "동작") {
            it.field("actions", buildJsonArray {
                addJsonObject { putJsonObject("to") { put("screen", scope.screen) } }
                addJsonObject { putJsonObject("to") { put("screen", "outside") } }
            })
        }
        val (all, copy) = original.copyScreen(scope.screen)
        val newTarget = FlowScene(all, copy).root!!.children.single().target
        assertNotEquals(target, newTarget)
        assertEquals(copy.screen, newTarget.str("owner"))
        val actions = copy.annotations(all).getValue(newTarget).design.rows("actions")
        assertEquals(copy.screen, actions.first().obj("to").str("screen"))
        assertEquals("outside", actions.last().obj("to").str("screen"))
        assertEquals(scope.annotations(original), scope.annotations(all))
    }

    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject

    @Test
    fun legacyScreenAndActionRetainStorageAnchors() {
        val legacy = listOf(
            json("""{"id":"settings","type":"flowSettings","frame":"phone"}"""),
            json("""{"id":"storage1","type":"flowScreen","screenId":"M-01","name":"첫 화면"}"""),
            json("""{"id":"item","type":"flowElement","kind":"button","x":20,"y":32,"w":80,"h":40,"value":"완료","annotated":true,"actions":[{"when":"누르면","to":"M-02","mode":"page"}]}"""),
            json("""{"id":"storage2","type":"flowScreen","screenId":"M-02","name":"완료"}"""),
        )
        val templates = json("""{"button":{"kind":"component","id":"wire:button","root":{"kind":"text","id":"txt","text":{"prop":"value"}}}}""")
        val view = legacy.legacyView(templates)
        val scope = FlowScope("storage1")
        val layer = FlowScene(view, scope).root!!.children.single()
        assertEquals("완료", layer.node.str("text"))
        assertEquals(FlowRect(20, 32, 80, 40), layer.freeRect())
        val annotation = scope.annotations(view).getValue(layer.target)
        assertEquals("item", annotation.flowId)
        assertEquals("storage2", annotation.design.rows("actions").single().obj("to").str("screen"))
        assertEquals("M-02", legacy[2].rows("actions").single().str("to"))
    }

    @Test
    fun resizingAndAlignmentKeepUnknownValues() {
        val initial = newFlow("phone", "M")
        val scope = FlowScope(initial.last().design.flowId)
        val frame = flowFrames.getValue("phone")
        val (one, target) = scope.addElement(initial, "rect", JsonObject(emptyMap()), frame, 15)
        val (both, _) = scope.addElement(one, "ellipse", JsonObject(emptyMap()), frame, 160)
        val custom = scope.editNode(both, target, "style.future", JsonPrimitive(2))
        val layers = FlowScene(custom, scope).root!!.children
        val aligned = scope.align(custom, layers, "top")
        val updated = FlowScene(aligned, scope).root!!.children
        assertEquals(15, updated.last().freeRect()?.y)
        val rect = updated.first().freeRect()!!
        val sized = scope.place(aligned, updated.first(), rect.resized(10, 8, -1, -1))
        val result = FlowScene(sized, scope).root!!.children.first()
        assertEquals(rect.copy(x = rect.x + 10, y = 23, width = 90, height = 92), result.freeRect())
        assertEquals("2", result.node.obj("style").str("future"))
    }

    @Test
    fun themePreviewUsesOnlyUnmodifiedTemplates() {
        val initial = newFlow("phone", "M")
        val scope = FlowScope(initial.last().design.flowId)
        val templates = json("""{"button":{"id":"wire:button","kind":"component","root":{"id":"body","kind":"box","style":{"fill":"#1f1f1d"}}}}""")
        val catalogs = json("""{"minimal/0.3.0":{"color":{"action":["#2445df","#9cb4ff"]}}}""")
        val (blocks, _) = scope.addElement(initial, "button", templates, flowFrames.getValue("phone"), 40)
        fun fill(data: FlowBlocks) = FlowScene(data, scope).root!!.children.first().node.obj("style").str("fill")
        assertEquals("#2445df", fill(blocks.themed(scope, templates, catalogs, "minimal")))
        assertEquals("#1f1f1d", fill(blocks))
        val custom = blocks.modifyModel("wire:button") { it.field("name", "내 부품") }
        assertEquals("#1f1f1d", fill(custom.themed(scope, templates, catalogs, "minimal")))
    }
}
