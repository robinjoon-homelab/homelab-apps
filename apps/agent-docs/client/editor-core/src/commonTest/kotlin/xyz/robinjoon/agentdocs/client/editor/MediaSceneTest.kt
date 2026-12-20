package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.*
import kotlin.math.PI
import kotlin.test.*

class MediaSceneTest {
    private val sample = """{"type":"excalidraw","version":2,"files":{"f":{"dataURL":"data:image/png;base64,AAAA"}},
        "custom":"preserve","appState":{"viewBackgroundColor":"#ffffff"},"elements":[
        {"id":"box","type":"rectangle","x":-150,"y":100,"width":65,"height":40,"customData":{"note":1}},
        {"id":"back","type":"arrow","x":100,"y":60,"width":75,"height":80,"points":[[0,0],[-75,-80]]},
        {"id":"weird","type":"magicframe","x":17,"y":24,"unknown":true},
        {"id":"locked","type":"ellipse","locked":true,"x":10,"y":2},
        {"id":"gone","type":"text","isDeleted":true,"text":"hidden"}]}"""

    @Test
    fun roundTripsEditsWithoutRewritingUnknownData() {
        val first = MediaDrawingScene(sample)
        val history = MediaHistory(first)
        assertEquals("box", first.hit(InkPoint(-125f,120f),1f)?.id)
        history.commit(first.move("box",5f,-20f).resize("box",135f,65f))
        val changed = history.current
        history.commit(changed.delete("box"))
        assertNull(history.current.figure("box"))
        history.undo()
        assertSame(changed, history.current)
        history.redo()
        assertNull(history.current.figure("box"))
        history.undo()
        history.commit(changed.resize("back",150f,160f))
        assertFalse(history.canRedo)
        val reloaded = MediaDrawingScene(history.current.source())
        assertEquals(MediaBounds(-145f,80f,135f,65f), reloaded.figure("box")?.bounds)
        assertEquals(listOf(InkPoint(175f,140f),InkPoint(25f,-20f)), reloaded.figure("back")?.points)
        assertEquals(first.figure("box")?.raw?.get("customData"), reloaded.figure("box")?.raw?.get("customData"))
        assertSame(reloaded, reloaded.delete("weird"))
        assertSame(reloaded, reloaded.move("locked",1f,1f))
        assertEquals(first.elements.drop(2),reloaded.elements.drop(2))
        assertEquals(first.scene["files"],reloaded.scene["files"])
        assertEquals(first.scene["custom"],reloaded.scene["custom"])
        assertFalse("hidden" in reloaded.picture())
        assertContains(reloaded.picture(), """x="-145.0" y="80.0" width="135.0" height="65.0"""")
    }

    @Test
    fun rendersAllToolsAtSceneCoordinatesAndEscapesLabels() {
        val points = listOf(InkPoint(15f,15f),InkPoint(0f,10f))
        var scene = MediaDrawingScene()
        for (type in listOf("rectangle","ellipse","line","arrow","freedraw","text")) {
            scene = scene.add(type,points,label = "label")
        }
        val label = scene.figures.last().id
        val pen = MediaPen("#1971c2","#ffc9c9",4,28)
        val result = MediaDrawingScene(scene.rename(label,"<unsafe>&").style(label,pen).source())
        assertEquals(6,result.figures.size)
        assertEquals("<unsafe>&",result.figure(label)?.text)
        val svg = result.picture()
        for (text in listOf("<ellipse", "<line", "<polyline", "<text", "&lt;unsafe&gt;&amp;", "#1971c2", "#ffc9c9")) {
            assertContains(svg,text)
        }
        assertFalse("<unsafe>" in svg)
    }

    @Test
    fun zoomAndRotationKeepPointerAndFixedCorner() {
        val view = MediaViewport(1.5f,-42f,60f)
        val point = InkPoint(-120f,5f)
        val cursor = view.screen(point)
        assertEquals(point, view.zoom(2f,cursor).scene(cursor))
        val scene = MediaDrawingScene(sample.replace("\"width\":65", "\"angle\":${PI/2},\"width\":65"))
        val before = scene.figure("box")!!
        val after = scene.resize("box",130f,80f).figure("box")!!
        fun corner(f: MediaFigure) = f.origin.turn(f.box.center,f.angle)
        assertEquals(corner(before).x,corner(after).x,0.001f)
        assertEquals(corner(before).y,corner(after).y,0.001f)
    }
}
