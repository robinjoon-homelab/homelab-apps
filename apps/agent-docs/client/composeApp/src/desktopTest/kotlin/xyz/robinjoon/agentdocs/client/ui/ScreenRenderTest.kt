package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme

/**
 * Renders every screen against the real local store at phone, tablet and desktop widths. It fails when a
 * screen throws while composing, and leaves PNGs in build/ui-snapshots for a look at the layout.
 */
class ScreenRenderTest {
    private val directory = createTempDirectory("agent-docs-ui").toFile()
    private val ui = RenderThread()
    private val output = File("build/ui-snapshots").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        ui.close()
        directory.deleteRecursively()
    }

    @Test
    fun `every screen renders at three widths`() {
        val store = ClientStore(directory.absolutePath)
        try {
            val documentId = runBlocking { store.documents("local").first().id }
            val routes = listOf(
                "home" to Route.Home,
                "space" to Route.Space("local"),
                "document" to Route.Document(documentId),
                "history" to Route.History(documentId),
                "search" to Route.Search("기기", null),
                "inbox" to Route.Inbox,
                "trash" to Route.Trash("local"),
                "settings" to Route.Settings,
                "login" to Route.Login,
            )
            for ((width, height, label) in listOf(Triple(390, 844, "phone"), Triple(800, 1000, "tablet"), Triple(1440, 900, "desktop"))) {
                val state = AppState(NoSavedLogin(store), ui.scope)
                state.touchInput = label != "desktop"
                val scene = ui.run {
                    ImageComposeScene(width * 2, height * 2, Density(2f), ui.dispatcher) {
                        AgentDocsTheme { AppRoot(state) }
                    }
                }
                try {
                    for ((name, route) in routes) {
                        ui.run { if (route == Route.Home) state.navigateTop(Route.Home) else state.navigate(route) }
                        settle(scene)
                        val png = ui.run { scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes }
                        assertTrue(png != null && png.isNotEmpty(), "$label/$name rendered nothing")
                        File(output, "$label-$name.png").writeBytes(png)
                    }
                    ui.run {
                        state.navigateTop(Route.Home)
                        state.paletteOpen = true
                    }
                    settle(scene)
                    File(output, "$label-palette.png").writeBytes(ui.run { scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes })
                    ui.run { state.paletteOpen = false }
                    assertTrue(state.spaces.any { it.slug == "local" }, "the local sample space did not load")
                } finally {
                    ui.run { scene.close() }
                }
            }
        } finally {
            store.close()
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
