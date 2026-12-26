package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/**
 * Renders the main screens at the 1505x1212 window the web was compared at, light and dark, with sample data
 * only. The PNGs in build/ui-snapshots/web-parity are for putting next to the web's screenshots.
 */
class WebParityRenderTest {
    private val ui = RenderThread()
    private val output = File("build/ui-snapshots/web-parity").apply { mkdirs() }

    @AfterTest
    fun cleanUp() = ui.close()

    @Test
    fun `main screens render at the web comparison size`() {
        val routes = listOf(
            "home" to Route.Home,
            "space" to Route.Space("team"),
            "search" to Route.Search("기기", null),
            "inbox" to Route.Inbox,
            "trash" to Route.Trash("team"),
            "history" to Route.History("d1"),
            "settings" to Route.Settings,
        )
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val state = AppState(SampleOwner(), ui.scope)
            state.touchInput = false
            state.themeMode = mode
            val scene = ui.run {
                ImageComposeScene(WIDTH, HEIGHT, Density(1f), ui.dispatcher) {
                    AgentDocsTheme(state.themeMode) { AppRoot(state) }
                }
            }
            try {
                val drawn = mutableMapOf<String, String>()
                for ((name, route) in routes) {
                    open(scene, state, route)
                    val image = ui.run { scene.render() }
                    assertEquals(WIDTH, image.width)
                    val png = image.encodeToData(EncodedImageFormat.PNG)?.bytes
                    assertTrue(png != null && png.isNotEmpty(), "$name rendered nothing")
                    val same = drawn.put(png.contentHashCode().toString() + ":" + png.size, name)
                    assertEquals(null, same, "$name drew the same picture as $same")
                    File(output, "${mode.name.lowercase()}-$name.png").writeBytes(png)
                }
                // The folded sidebar shows the web's top bar instead.
                open(scene, state, Route.Space("team"))
                ui.run { state.sidebarCollapsed = true }
                settle(scene)
                File(output, "${mode.name.lowercase()}-space-folded.png")
                    .writeBytes(ui.run { scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes })
            } finally {
                ui.run { scene.close() }
            }
        }
    }

    /** Opens [route] as the sidebar does and renders until it is the screen shown and its loads finished. */
    private fun open(scene: ImageComposeScene, state: AppState, route: Route) {
        ui.run { state.navigateTop(route) }
        var time = 0L
        repeat(200) {
            if (state.route == route) return@repeat
            ui.run { scene.render(time) }
            time += 50_000_000L
            Thread.sleep(20)
        }
        assertEquals(route, state.route, "the screen asked for is the one shown")
        // The sidebar adds one visit like a browser link on the desktop; nothing else was opened on the way.
        assertEquals(route, state.backStack.last())
        assertEquals(emptyList(), state.forwardStack)
        settle(scene)
        assertEquals(route, state.route, "nothing opened another screen while it loaded")
    }

    /** Renders frames until loads finish; the store answers on its own threads. */
    private fun settle(scene: ImageComposeScene) {
        var time = 0L
        repeat(30) {
            ui.run { scene.render(time) }
            time += 50_000_000L
            Thread.sleep(40)
        }
    }

    private companion object {
        const val WIDTH = 1505
        const val HEIGHT = 1212
    }
}
