package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.ui.features.FlowBody
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme

/**
 * Renders every screen against a made-up owner at phone, tablet and desktop widths. It fails when a screen
 * throws while composing, and leaves PNGs in build/ui-snapshots for a look at the layout.
 */
class ScreenRenderTest {
    private val ui = RenderThread()
    private val output = File("build/ui-snapshots").apply { mkdirs() }

    @AfterTest
    fun cleanUp() = ui.close()

    @Test
    fun `every screen renders at three widths`() {
        val routes = listOf(
            "home" to Route.Home,
            "space" to Route.Space("team"),
            "history" to Route.History("d1"),
            "search" to Route.Search("기기", null),
            "inbox" to Route.Inbox,
            "trash" to Route.Trash("team"),
            "settings" to Route.Settings,
        )
        for ((width, height, label) in listOf(Triple(390, 844, "phone"), Triple(800, 1000, "tablet"), Triple(1440, 900, "desktop"))) {
            val state = AppState(SampleOwner(), ui.scope)
            state.touchInput = label != "desktop"
            render(width, height, { AppRoot(state) }) { save ->
                for ((name, route) in routes) {
                    ui.run { if (route == Route.Home) state.navigateTop(Route.Home) else state.navigate(route) }
                    save("$label-$name")
                    assertEquals(route, state.route, "$label/$name opened another screen")
                }
                ui.run {
                    state.navigateTop(Route.Home)
                    state.newDocument = NewDocumentRequest("team", "guides")
                }
                save("$label-new-document")
                ui.run {
                    state.newDocument = null
                    state.paletteOpen = true
                }
                save("$label-palette")
                ui.run { state.paletteOpen = false }
                assertTrue(state.spaces.any { it.slug == "team" }, "the sample space did not load")
            }
            val signedOut = AppState(FakeSessionStore().store, ui.scope)
            render(width, height, { AppRoot(signedOut) }) { save -> save("$label-login") }
            val flow = ui.run { sampleFlow(state, ui.scope) }
            render(width, height, { FlowBody(flow) }) { save -> save("$label-flow") }
        }
    }

    /** Draws [content] at 2x and hands [use] a function that writes the settled picture under a name. */
    private fun render(width: Int, height: Int, content: @Composable () -> Unit, use: ((String) -> Unit) -> Unit) {
        val scene = ui.run {
            ImageComposeScene(width * 2, height * 2, Density(2f), ui.dispatcher) { AgentDocsTheme(content = content) }
        }
        try {
            use { name ->
                settle(scene)
                val png = ui.run { scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes }
                assertTrue(png != null && png.isNotEmpty(), "$name rendered nothing")
                File(output, "$name.png").writeBytes(png)
            }
        } finally {
            ui.run { scene.close() }
        }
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
}
