package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import xyz.robinjoon.agentdocs.client.ClientNotification
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.RemoteOperation
import xyz.robinjoon.agentdocs.client.SessionRestore
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/**
 * The local sample shown as a signed-in owner, so the shell draws what the web shows a logged-in owner: the
 * settings links and the account at the bottom. Server-only calls fail quietly; nothing reaches a network,
 * the keychain or the user's session file.
 */
private class SampleOwner(base: ClientStore) : ClientStore by base {
    override val login: String = "sample-owner"
    override val owner: Boolean = true
    override val server: String = "https://docs.example.invalid"
    override suspend fun restoreSession() = SessionRestore.NONE
    override suspend fun logout() = error("tests do not touch the saved login")
    override suspend fun <T> execute(operation: RemoteOperation<T>): T = error("샘플 데이터에는 서버가 없습니다.")

    // Made-up notifications so the inbox draws its rows; no person or document here exists.
    override suspend fun inbox(unreadOnly: Boolean): List<ClientNotification> = listOf(
        ClientNotification(
            "n1", "d1", "t1", "local", "샘플 설계 문서", "sample-reviewer", "@sample-owner 이 문단의 기준을 확인해 주세요.",
            "2026-12-20T00:00:00Z", read = false, kind = "mention", actorLogin = "sample-reviewer",
        ),
        ClientNotification(
            "n2", "d2", "t2", "local", "", "Claude", "검토 의견을 반영해 표를 고쳤습니다.",
            "2026-12-19T00:00:00Z", read = false, kind = "reply", actorAgent = "Claude", actorLogin = "sample-owner",
        ),
        ClientNotification(
            "n3", "d3", null, "local", "샘플 운영 문서", "sample-editor", "담당 문서에 남긴 새 댓글입니다.",
            "2026-12-01T00:00:00Z", read = true, kind = "assigned_comment", actorLogin = "sample-editor",
        ),
    ).filter { !unreadOnly || !it.read }

    override suspend fun markRead(id: String) = Unit
    override suspend fun markAllRead() = Unit
}

/**
 * Renders the main screens at the 1505x1212 window the web was compared at, light and dark, with sample data
 * only. The PNGs in build/ui-snapshots/web-parity are for putting next to the web's screenshots.
 */
class WebParityRenderTest {
    private val directory = createTempDirectory("agent-docs-parity").toFile()
    private val ui = RenderThread()
    private val output = File("build/ui-snapshots/web-parity").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        ui.close()
        directory.deleteRecursively()
    }

    @Test
    fun `main screens render at the web comparison size`() {
        val base = ClientStore(directory.absolutePath)
        try {
            val documentId = runBlocking { base.documents("local").first().id }
            val routes = listOf(
                "document" to Route.Document(documentId),
                "home" to Route.Home,
                "space" to Route.Space("local"),
                "search" to Route.Search("기기", null),
                "inbox" to Route.Inbox,
                "trash" to Route.Trash("local"),
                "history" to Route.History(documentId),
                "settings" to Route.Settings,
            )
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                val state = AppState(SampleOwner(base), ui.scope)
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
                        // Leaving the document waits for its save, so the test waits for the screen it asked for.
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
                    open(scene, state, Route.Document(documentId))
                    ui.run { state.sidebarCollapsed = true }
                    settle(scene)
                    File(output, "${mode.name.lowercase()}-document-folded.png")
                        .writeBytes(ui.run { scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes })
                    ui.run { state.sidebarCollapsed = false }
                } finally {
                    ui.run { scene.close() }
                }
            }
        } finally {
            base.close()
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
