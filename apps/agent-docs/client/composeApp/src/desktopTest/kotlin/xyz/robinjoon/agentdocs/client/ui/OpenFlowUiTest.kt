package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.editor.flow.FlowBlocks
import xyz.robinjoon.agentdocs.client.editor.flow.design
import xyz.robinjoon.agentdocs.client.editor.flow.field
import xyz.robinjoon.agentdocs.client.editor.flow.flowId
import xyz.robinjoon.agentdocs.client.editor.flow.models
import xyz.robinjoon.agentdocs.client.editor.flow.modifyModel
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow
import xyz.robinjoon.agentdocs.client.editor.flow.obj
import xyz.robinjoon.agentdocs.client.editor.flow.str
import xyz.robinjoon.agentdocs.client.openFlow
import xyz.robinjoon.agentdocs.client.ui.features.FlowBody
import xyz.robinjoon.agentdocs.client.ui.features.FlowSession
import xyz.robinjoon.agentdocs.client.ui.features.NativeFile
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckStatus
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** A document as the server keeps it: every write leaves a new version. */
private class StoredFlow(val id: String, @Volatile var path: String, @Volatile var title: String) {
    @Volatile var version = 1L
    @Volatile var status = "draft"
    @Volatile var tags = JsonArray(emptyList())
    @Volatile var trashed = false
    @Volatile var blocks: FlowBlocks = newFlow("phone", "M")
    val screen get() = blocks.models("screen").single().design

    /** Someone else's write: this screen hears of it only from the notice. */
    fun changeElsewhere(change: StoredFlow.() -> Unit) {
        change()
        version++
    }

    fun nameScreen(name: String) {
        blocks = blocks.modifyModel(screen.flowId) { it.field("name", name) }
    }

    fun json() = buildJsonObject {
        put("id", id)
        put("type", "flow")
        put("path", path)
        put("title", title)
        put("permission", "edit")
        put("status", status)
        if (trashed) put("trashedAt", "2026-12-20T00:00:00Z")
        put("version", version)
        put("revision", version)
        put("blocks", JsonArray(blocks))
        put("tags", tags)
        putJsonObject("space") { put("slug", "team") }
    }
}

/** The server's rules a move meets: documents below move along with a new version, and a stale base is a 409. */
private class FlowServer : AutoCloseable {
    private val http = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    private val threads = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    val origin = "http://127.0.0.1:${http.address.port}"
    val parent = StoredFlow("d1", "guides", "샘플 흐름")
    val child = StoredFlow("d2", "guides/child", "하위 흐름")
    private val documents = listOf(parent, child, StoredFlow("d3", "plans/search", "검색 흐름"))

    /** A move waits here, so a test can type while it is on its way. */
    var moveGate = CountDownLatch(0)
    val moveArrived = CountDownLatch(1)

    /** A body save waits here, so a test can look at the screen before the document is saved. */
    @Volatile var saveGate = CountDownLatch(0)

    /** Writes to addresses with this ending fail as when the server breaks. */
    @Volatile var broken: String? = null
    @Volatile var headerWrites = 0

    /** Change notices wait here, so the open screen does not know yet. */
    @Volatile var notices = true
    private val told = ConcurrentHashMap<String, Long>()
    private val read = ConcurrentHashMap<String, Long>()
    private val refreshed = ConcurrentHashMap<String, Long>()

    init {
        http.executor = threads
        http.createContext("/") { runCatching { answer(it) } }
        http.start()
    }

    /** The open screen has read the newest version after the notice for it, so no answer to a notice is on its way. */
    fun caughtUp(document: StoredFlow) = document.version.let { told[document.id] == it && refreshed[document.id] == it }

    private fun HttpExchange.reply(body: String, status: Int = 200) {
        val bytes = body.encodeToByteArray()
        sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) responseBody.write(bytes)
        close()
    }

    private fun answer(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val body = exchange.requestBody.readBytes().decodeToString()
        val document = documents.find { path == "/api/documents/${it.id}" || path.startsWith("/api/documents/${it.id}/") }
        exchange.responseHeaders.add("Set-Cookie", "XSRF-TOKEN=test; Path=/")
        when {
            path == "/api/me" -> exchange.reply("""{"login":"writer","owner":false}""")
            path == "/api/spaces" -> exchange.reply("[$SPACE]")
            path == "/api/spaces/team" -> exchange.reply(SPACE)
            path == "/api/spaces/team/documents" -> exchange.reply(JsonArray(documents.map { JsonObject(it.json() - "blocks") }).toString())
            path == "/api/spaces/team/assets" -> exchange.reply("""{"id":"uploaded"}""", 201)
            path == "/api/inbox/count" -> exchange.reply("""{"unread":0}""")
            path.endsWith("/favorite") -> exchange.reply("""{"enabled":false}""")
            document == null -> exchange.reply("", 204)
            path.endsWith("/events") -> notify(exchange, document)
            path.endsWith("/threads") -> {
                read[document.id]?.let { refreshed[document.id] = it }
                exchange.reply("[]")
            }
            path.endsWith("/finalize") ->
                exchange.reply("", if (exchange.requestURI.query == "baseVersion=${document.version}") 204 else 409)
            // As the server does, an image is handed out only when a saved document contains it.
            "/assets/" in path -> if (path.split('/')[5] !in document.blocks.toString()) exchange.reply("""{"code":"not_found"}""", 404) else {
                exchange.sendResponseHeaders(200, PICTURE.size.toLong())
                exchange.responseBody.write(PICTURE)
                exchange.close()
            }
            broken?.let(path::endsWith) == true && exchange.requestMethod != "GET" -> exchange.reply("", 500)
            path.endsWith("/content") -> {
                saveGate.await()
                write(exchange, document, body) { sent -> document.blocks = sent.getValue("blocks").jsonArray.map { it.jsonObject } }
            }
            exchange.requestMethod == "PATCH" -> {
                headerWrites++
                moveArrived.countDown()
                moveGate.await()
                write(exchange, document, body) { sent ->
                    sent["path"]?.let { move(document, it.jsonPrimitive.content) }
                    sent["title"]?.let { document.title = it.jsonPrimitive.content }
                    sent["status"]?.let { document.status = it.jsonPrimitive.content }
                    sent["tags"]?.let { document.tags = it.jsonArray }
                }
            }
            exchange.requestMethod == "GET" -> {
                read[document.id] = document.version
                exchange.reply(document.json().toString())
            }
            else -> exchange.reply("", 204)
        }
    }

    @Synchronized
    private fun write(exchange: HttpExchange, document: StoredFlow, body: String, change: (JsonObject) -> Unit) {
        val sent = Json.parseToJsonElement(body).jsonObject
        if (sent.getValue("baseVersion").jsonPrimitive.long != document.version) return exchange.reply("""{"code":"conflict"}""", 409)
        change(sent)
        document.version++
        exchange.reply(document.json().toString())
    }

    private fun move(document: StoredFlow, path: String) {
        val from = document.path + "/"
        document.path = path
        documents.filter { it.path.startsWith(from) }.forEach {
            it.path = path + "/" + it.path.removePrefix(from)
            it.version++
        }
    }

    private fun notify(exchange: HttpExchange, document: StoredFlow) {
        exchange.responseHeaders.add("Content-Type", "text/event-stream")
        exchange.sendResponseHeaders(200, 0)
        // As the server does, it tells once right after connecting, for what changed before that.
        var seen = 0L
        while (true) {
            if (notices && document.version != seen) {
                seen = document.version
                read.remove(document.id)
                refreshed.remove(document.id)
                told[document.id] = seen
                exchange.responseBody.write("event:invalidate\ndata:{}\n\n".encodeToByteArray())
                exchange.responseBody.flush()
            }
            Thread.sleep(20)
        }
    }

    override fun close() {
        moveGate.countDown()
        saveGate.countDown()
        http.stop(0)
        threads.shutdownNow()
    }

    companion object {
        val PICTURE: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",
        )
        const val SPACE = """{"slug":"team","name":"팀 문서","permission":"edit","id":"team-id","documentCount":3,
            "lastActivityAt":"2026-12-20T00:00:00Z"}"""
    }
}

/** An open document that is moved in the tree, or changed, renamed or trashed elsewhere, while the user works on it. */
@OptIn(ExperimentalTestApi::class)
class OpenFlowUiTest {
    private val directory = createTempDirectory("open-flow").toFile()

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    /**
     * The app's own store, signed in to [origin]. The shared module keeps this constructor internal and this module
     * may not use its HTTP library, so the test calls the compiled one instead of adding a way in for tests only.
     */
    private fun store(origin: String): ClientStore {
        val type = Class.forName("xyz.robinjoon.agentdocs.client.Store")
        val vault = Class.forName("xyz.robinjoon.agentdocs.client.SessionVault")
        val saved = Proxy.newProxyInstance(vault.classLoader, arrayOf(vault)) { _, method, _ ->
            if (method.name.startsWith("read")) """{"origin":"$origin","cookie":"test"}""" else null
        }
        val constructor = type.declaredConstructors.single { it.parameterCount == 6 }
        val defaultClient = 0b10
        return constructor.newInstance(directory.absolutePath, null, saved, origin, defaultClient, null) as ClientStore
    }

    private fun editing(
        open: (FlowServer) -> StoredFlow,
        key: String = FeatureKeys.DESIGN,
        test: ComposeUiTest.(FlowServer) -> Unit,
    ) = FlowServer().use { server ->
        val store = store(server.origin)
        try {
            runDesktopComposeUiTest(1500, 1000) {
                lateinit var state: AppState
                setContent {
                    // The app's scope, as in AppContent: every state change stays on the one UI thread.
                    val scope = rememberCoroutineScope()
                    state = remember { AppState(store, scope).apply { touchInput = false } }
                    AgentDocsTheme(ThemeMode.LIGHT) { AppRoot(state) }
                }
                waitUntil(timeoutMillis = 10_000) { state.spaces.isNotEmpty() }
                val document = open(server)
                runOnIdle { state.navigate(Route.Feature(key, "team", document.id)) }
                waitUntil(timeoutMillis = 10_000) { state.openDocument?.id == document.id && server.caughtUp(document) && shows(SAVED) }
                test(server)
            }
        } finally {
            store.close()
        }
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.row(name: String) = onNode(
        hasText(name) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasAnyAncestor(hasContentDescription("사이드바")),
    )

    /** Drops the parent document on the "plans" folder. */
    private fun ComposeUiTest.moveParentToPlans() {
        val delta = row("plans").fetchSemanticsNode().boundsInRoot.center - row("샘플 흐름").fetchSemanticsNode().boundsInRoot.center
        row("샘플 흐름").performMouseInput {
            moveTo(center)
            press()
            repeat(10) { moveBy(delta / 10f) }
            release()
        }
    }

    private fun ComposeUiTest.type(name: String) =
        onNode(hasText("새 화면") and hasSetTextAction()).performTextReplacement(name)

    /** The notice about the move has been handled and the screen still edits: what is typed next reaches the server. */
    private fun ComposeUiTest.stillEditing(server: FlowServer, document: StoredFlow) {
        waitUntil(timeoutMillis = 10_000) { server.caughtUp(document) && shows(document.path.replace("/", " / ")) }
        waitForIdle()
        assertTrue(!shows(CONFLICT) && shows(SAVED), "a move alone is no conflict")
        type("옮긴 뒤 입력")
        waitUntil(timeoutMillis = 10_000) { document.screen.str("name") == "옮긴 뒤 입력" && shows(SAVED) }
        assertTrue(!shows(CONFLICT))
    }

    @Test
    fun `the open document goes on being edited after it moved`() = editing({ it.parent }) { server ->
        moveParentToPlans()
        waitUntil(timeoutMillis = 10_000) { server.parent.path == "plans/guides" }
        stillEditing(server, server.parent)
    }

    @Test
    fun `the open document goes on being edited after one above it moved`() = editing({ it.child }) { server ->
        moveParentToPlans()
        waitUntil(timeoutMillis = 10_000) { server.child.path == "plans/guides/child" }
        stillEditing(server, server.child)
    }

    @Test
    fun `input typed while the move is on its way is saved after it`() {
        for (open in listOf(FlowServer::parent, FlowServer::child)) editing(open) { server ->
            val document = open(server)
            server.moveGate = CountDownLatch(1)
            moveParentToPlans()
            waitUntil(timeoutMillis = 10_000) { server.moveArrived.count == 0L }
            type("옮기는 중 입력")
            // The typing pause passes while the move is still unanswered.
            mainClock.advanceTimeBy(2_000)
            waitForIdle()
            server.moveGate.countDown()

            waitUntil(timeoutMillis = 10_000) { document.screen.str("name") == "옮기는 중 입력" && server.caughtUp(document) && shows(SAVED) }
            assertTrue(document.path.startsWith("plans/guides") && !shows(CONFLICT))
        }
    }

    @Test
    fun `a body changed elsewhere still stops editing`() = editing({ it.parent }) { server ->
        server.parent.changeElsewhere { nameScreen("다른 사람의 변경") }
        waitUntil(timeoutMillis = 10_000) { shows(CONFLICT) }
        onNodeWithText("다른 변경이 있어 저장을 멈췄습니다.").assertExists()
        assertEquals("다른 사람의 변경", server.parent.screen.str("name"))
    }

    @Test
    fun `a move does not hide a body changed elsewhere just before it`() {
        for (open in listOf(FlowServer::parent, FlowServer::child)) editing(open) { server ->
            val document = open(server)
            server.notices = false
            document.changeElsewhere { nameScreen("다른 사람의 변경") }
            moveParentToPlans()
            waitUntil(timeoutMillis = 10_000) { document.path.startsWith("plans/guides") && shows(CONFLICT) }
            assertEquals("다른 사람의 변경", document.screen.str("name"), "the change made elsewhere is not overwritten")

            // Nothing typed here is left to save, so the conflict does not hold the user on the document.
            row("홈").performClick()
            waitUntil(timeoutMillis = 10_000) { shows("내 스페이스") }
        }
    }

    @Test
    fun `a status picked while the move is on its way leaves the document where it moved`() = editing({ it.parent }) { server ->
        server.moveGate = CountDownLatch(1)
        moveParentToPlans()
        waitUntil(timeoutMillis = 10_000) { server.moveArrived.count == 0L }
        onNodeWithText("초안   ▾").performClick()
        onNodeWithText("확정").performClick()
        waitForIdle()
        server.moveGate.countDown()

        waitUntil(timeoutMillis = 10_000) { server.parent.status == "confirmed" && server.caughtUp(server.parent) }
        assertEquals("plans/guides", server.parent.path)
        assertEquals("plans/guides/child", server.child.path)
    }

    @Test
    fun `the info dialog sends only what was changed in it`() {
        for (key in listOf(FeatureKeys.DESIGN, FeatureKeys.FLOW)) editing({ it.parent }, key) { server ->
            onNodeWithContentDescription("문서 메뉴").performClick()
            onNodeWithText("문서 정보").performClick()
            server.parent.changeElsewhere {
                title = "다른 곳에서 바꾼 제목"
                path = "renamed"
                status = "in_review"
            }
            waitUntil(timeoutMillis = 10_000) { server.caughtUp(server.parent) }
            onNode(hasText("태그", substring = true) and hasSetTextAction()).performTextReplacement("새태그")
            onNodeWithText("적용").performClick()

            waitUntil(timeoutMillis = 10_000) { server.parent.tags.toString() == """["새태그"]""" }
            val kept = server.parent.run { listOf(title, path, status) }
            assertEquals(listOf("다른 곳에서 바꾼 제목", "renamed", "in_review"), kept, key)
        }
    }

    private fun ComposeUiTest.openInfo() {
        onNodeWithContentDescription("문서 메뉴").performClick()
        onNodeWithText("문서 정보").performClick()
    }

    private fun ComposeUiTest.infoField(label: String) = onNode(hasText(label, substring = true) and hasSetTextAction())

    @Test
    fun `the info dialog does not overwrite a field changed elsewhere and keeps what was typed`() {
        for (known in listOf(true, false)) editing({ it.parent }) { server ->
            openInfo()
            server.notices = known
            server.parent.changeElsewhere { title = "다른 사람의 제목" }
            if (known) waitUntil(timeoutMillis = 10_000) { server.caughtUp(server.parent) }
            infoField("제목").performTextReplacement("내 제목")
            infoField("태그").performTextReplacement("새태그")
            onNodeWithText("적용").performClick()

            waitUntil(timeoutMillis = 10_000) { shows("저장하지 않았습니다") }
            onNodeWithText("지금 값: 제목 다른 사람의 제목", substring = true).assertExists()
            infoField("제목").assertTextContains("내 제목")
            infoField("태그").assertTextContains("새태그")
            assertEquals("다른 사람의 제목", server.parent.title)
            assertEquals("[]", server.parent.tags.toString(), "nothing of the edit is saved on its own")
            assertEquals(if (known) 0 else 1, server.headerWrites)
        }
    }

    @Test
    fun `the info dialog saves over an unseen change to other fields`() = editing({ it.parent }) { server ->
        openInfo()
        server.notices = false
        server.parent.changeElsewhere { title = "다른 사람의 제목" }
        infoField("태그").performTextReplacement("새태그")
        onNodeWithText("적용").performClick()

        waitUntil(timeoutMillis = 10_000) { server.parent.tags.toString() == """["새태그"]""" && !shows("쉼표로 구분합니다.") }
        assertEquals("다른 사람의 제목", server.parent.title)
    }

    @Test
    fun `a status picked over an unseen one does not overwrite it`() = editing({ it.parent }) { server ->
        server.notices = false
        server.parent.changeElsewhere { status = "in_review" }
        onNodeWithText("초안   ▾").performClick()
        onNodeWithText("확정").performClick()

        waitUntil(timeoutMillis = 10_000) { shows("저장하지 않았습니다") }
        assertEquals("in_review", server.parent.status)
    }

    @Test
    fun `the info dialog stays open with its input until the change is saved`() {
        for (failing in listOf("/content", "/d1")) editing({ it.parent }) { server ->
            server.broken = failing
            type("저장할 이름")
            openInfo()
            infoField("제목").performTextReplacement("내 제목")
            onNodeWithText("적용").performClick()

            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("적용") and isEnabled()).fetchSemanticsNodes().isNotEmpty() || !shows("적용") }
            waitForIdle()
            infoField("제목").assertTextContains("내 제목")
            assertEquals("샘플 흐름", server.parent.title)

            server.broken = null
            onNodeWithText("적용").performClick()
            waitUntil(timeoutMillis = 10_000) { server.parent.title == "내 제목" && !shows("쉼표로 구분합니다.") }
            assertEquals("저장할 이름", server.parent.screen.str("name"))
        }
    }

    /** Opens a screen on its own; the test gets it with a way to put an image in it. */
    private fun drawing(test: ComposeUiTest.(FlowServer, FlowSession, (String) -> Unit) -> Unit) = FlowServer().use { server ->
        val store = store(server.origin)
        try {
            runBlocking { store.restoreSession() }
            val document = runBlocking { store.openFlow(server.parent.id) }
            runDesktopComposeUiTest(1500, 1000) {
                lateinit var session: FlowSession
                setContent {
                    val scope = rememberCoroutineScope()
                    session = remember {
                        val state = AppState(store, scope).apply { sessionCheck.start() }
                        FlowSession(state, document, JsonObject(emptyMap()), scope, true)
                    }
                    AgentDocsTheme(ThemeMode.LIGHT) { FlowBody(session) }
                }
                waitUntil(timeoutMillis = 10_000) { session.app.sessionCheck.status is SessionCheckStatus.Ready }
                test(server, session) { asset ->
                    runOnIdle {
                        session.change(session.blocks.modifyModel(session.scope.screen) { screen ->
                            screen.field("root", screen.obj("root").field("children", buildJsonArray {
                                addJsonObject {
                                    put("kind", "image")
                                    put("id", "picture")
                                    put("asset", asset)
                                    put("alt", "예시 사진")
                                }
                            }))
                        })
                    }
                }
            }
        } finally {
            store.close()
        }
    }

    private fun ComposeUiTest.pictureDrawn() = onAllNodesWithContentDescription("예시 사진").fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `an uploaded image is drawn before the document is saved`() = drawing { server, session, place ->
        server.saveGate = CountDownLatch(1)
        val asset = runBlocking { session.uploadImage(NativeFile("a.png", "image/png", FlowServer.PICTURE)) }
        place(asset)

        waitUntil(timeoutMillis = 10_000) { pictureDrawn() }
        assertTrue("uploaded" !in server.parent.blocks.toString())
    }

    @Test
    fun `an image the server refused before the save is drawn after it`() = drawing { server, session, place ->
        place("elsewhere")
        waitUntil(timeoutMillis = 10_000) { shows("예시 사진") }
        assertTrue(!pictureDrawn())

        mainClock.advanceTimeBy(2_000)
        waitUntil(timeoutMillis = 10_000) { "elsewhere" in server.parent.blocks.toString() && pictureDrawn() }
        assertTrue(!session.dirty)
    }

    @Test
    fun `a document trashed elsewhere says why editing stopped and keeps the draft to copy`() {
        for (draft in listOf(true, false)) editing({ it.parent }) { server ->
            if (draft) type("내 초안")
            server.parent.changeElsewhere { trashed = true }

            waitUntil(timeoutMillis = 10_000) { shows(CONFLICT) }
            onNodeWithText("다른 변경이 있어 저장을 멈췄습니다.").assertExists()
            onNodeWithText("최신 내용 열기").assertExists()
            assertEquals(draft, shows("초안 복사"))
            assertEquals(draft, shows("내 초안"))
        }
    }

    private companion object {
        const val SAVED = "✓ 저장됨"
        const val CONFLICT = "저장 충돌"
    }
}
